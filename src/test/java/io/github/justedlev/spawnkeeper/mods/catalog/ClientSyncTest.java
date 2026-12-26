package io.github.justedlev.spawnkeeper.mods.catalog;

import io.github.justedlev.spawnkeeper.Configuration;
import io.github.justedlev.spawnkeeper.UserException;
import io.github.justedlev.spawnkeeper.files.AppStorage;
import io.github.justedlev.spawnkeeper.model.ServerProfile;
import io.github.justedlev.spawnkeeper.mods.catalog.ClientSync.Item;
import io.github.justedlev.spawnkeeper.mods.catalog.ClientSync.Plan;
import io.github.justedlev.spawnkeeper.mods.catalog.ClientSync.State;
import io.github.justedlev.spawnkeeper.mods.catalog.ModSide.ClientNeed;
import io.github.justedlev.spawnkeeper.server.Server;
import io.github.justedlev.spawnkeeper.server.ServerManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientSyncTest {

    @TempDir
    Path directory;

    private FakeModrinth modrinth;
    private ClientSync sync;
    private Server server;
    private Path serverMods;
    private Path client;
    private Path clientMods;

    @BeforeEach
    void setUp() throws Exception {
        modrinth = new FakeModrinth();
        sync = new ClientSync(modrinth.catalog());
        Path files = Files.createDirectory(directory.resolve("server"));
        serverMods = Files.createDirectory(files.resolve("mods"));
        client = Files.createDirectory(directory.resolve("client"));
        clientMods = Files.createDirectory(client.resolve("mods"));
        server = new ServerManager(AppStorage.inHome(directory), Configuration.defaults())
                .add(ServerProfile.create("Test", ModTargetTest.launcher(files, "1.21.1")));
    }

    @AfterEach
    void tearDown() {
        modrinth.close();
    }

    @Test
    void sortsModsBySide() throws Exception {
        modrinth.version("a1", "A");
        modrinth.version("b1", "B").with("environment", "server_only");
        modrinth.version("c1", "C").with("environment", "client_or_server");
        modrinth.version("d1", "D").with("environment", null);
        for (String id : List.of("a1", "b1", "c1", "d1", "own")) {
            put(serverMods, id);
        }
        Plan plan = sync.plan(server, client);
        assertEquals(List.of("Mod B"), plan.serverOnly());
        assertEquals(ClientNeed.REQUIRED, item(plan, "Mod A").need());
        assertEquals(ClientNeed.OPTIONAL, item(plan, "Mod C").need());
        assertEquals(ClientNeed.UNKNOWN, item(plan, "Mod D").need());
        assertEquals(ClientNeed.UNKNOWN, item(plan, "own.jar").need());
        assertEquals(List.of(), ModFolderTest.names(clientMods));
    }

    @Test
    void addsChosenModsAndTheirDependencies() throws Exception {
        modrinth.version("a1", "A").needs("required", "B", null).needs("required", "C", null)
                .needs("required", "D", null);
        modrinth.version("b1", "B").with("environment", "client_or_server");
        modrinth.version("c1", "C").with("environment", "client_only").needs("required", "E", null);
        modrinth.version("e1", "E").with("environment", "client_only");
        modrinth.version("d1", "D").with("game_versions", List.of("1.20.1"));
        put(serverMods, "a1");
        put(serverMods, "b1");
        put(clientMods, "own");

        Plan plan = sync.plan(server, client);
        // The server does not have the two client mods, so they come from the catalog.
        assertEquals(List.of("Mod A", "Mod B", "Mod C", "Mod E"), plan.items().stream().map(Item::title).toList());
        assertTrue(plan.items().stream().allMatch(item -> item.need() == ClientNeed.REQUIRED));
        assertEquals(Set.of("B", "C"), item(plan, "Mod A").requires());
        assertEquals(List.of("catalog.sync.dependency"), plan.notices().stream().map(InstallPlan.Notice::key).toList());

        assertEquals(
                Optional.empty(), sync.apply(
                        server, plan, plan.items(), value -> {
                        }
                )
        );
        assertEquals(List.of("C-c1.jar", "E-e1.jar", "a1.jar", "b1.jar", "own.jar"), ModFolderTest.names(clientMods));
        assertEquals("content of c1", Files.readString(clientMods.resolve("C-c1.jar")));
        assertEquals(List.of("mods"), ModFolderTest.names(client));
        assertEquals(List.of("a1.jar", "b1.jar"), ModFolderTest.names(serverMods));
        assertTrue(sync.plan(server, client).items().stream().allMatch(item -> item.state() == State.PRESENT));
    }

    @Test
    void replacesOnlyChosenConflictsAndKeepsOldFiles() throws Exception {
        modrinth.version("a1", "A");
        modrinth.version("a2", "A");
        modrinth.version("b1", "B");
        put(serverMods, "a1");
        put(serverMods, "b1");
        put(clientMods, "a2");
        put(clientMods, "own");
        Files.writeString(clientMods.resolve("B1.jar"), "another mod with the same name");

        Plan plan = sync.plan(server, client);
        Item other = item(plan, "Mod A");
        assertEquals(State.CONFLICT, other.state());
        assertEquals("a2.jar", other.replaced().get(0).entry().fileName());
        assertEquals(State.CONFLICT, item(plan, "Mod B").state());

        Path kept = sync.apply(
                server, plan, List.of(other), value -> {
                }
        ).orElseThrow();
        assertEquals(List.of("B1.jar", "a1.jar", "own.jar"), ModFolderTest.names(clientMods));
        assertEquals("another mod with the same name", Files.readString(clientMods.resolve("B1.jar")));
        assertEquals(client.toRealPath(), kept.getParent());
        assertEquals("content of a2", Files.readString(kept.resolve("a2.jar")));
    }

    @Test
    void changesNothingIfFilesChangedMeanwhile() throws Exception {
        modrinth.version("a1", "A");
        modrinth.version("a2", "A");
        put(serverMods, "a1");
        Plan added = sync.plan(server, client);
        put(clientMods, "a2");
        Plan replaced = sync.plan(server, client);

        Files.writeString(clientMods.resolve("a2.jar"), "changed by the user");
        assertProblem(
                "error.catalog.changed", () -> sync.apply(
                        server, replaced, replaced.items(), value -> {
                        }
                )
        );
        Files.writeString(clientMods.resolve("a1.jar"), "added by the user");
        assertProblem(
                "error.catalog.file-exists", () -> sync.apply(
                        server, added, added.items(), value -> {
                        }
                )
        );
        Files.writeString(serverMods.resolve("a1.jar"), "changed on the server");
        assertProblem(
                "error.catalog.changed", () -> sync.apply(
                        server, added, added.items(), value -> {
                        }
                )
        );

        assertEquals(List.of("a1.jar", "a2.jar"), ModFolderTest.names(clientMods));
        assertEquals("changed by the user", Files.readString(clientMods.resolve("a2.jar")));
        assertEquals("added by the user", Files.readString(clientMods.resolve("a1.jar")));
        assertEquals(List.of("mods"), ModFolderTest.names(client));
    }

    @Test
    void changesNothingIfDownloadIsDamaged() throws Exception {
        modrinth.version("a1", "A").needs("required", "B", null);
        modrinth.version("b1", "B").with("environment", "client_only")
                .file("hashes", Map.of("sha512", "0".repeat(128)));
        put(serverMods, "a1");
        Plan plan = sync.plan(server, client);
        assertProblem(
                "error.download.checksum", () -> sync.apply(
                        server, plan, plan.items(), value -> {
                        }
                )
        );
        assertEquals(List.of(), ModFolderTest.names(clientMods));
    }

    @Test
    void warnsAboutModsThatDoNotFit() throws Exception {
        modrinth.version("a1", "A").needs("incompatible", "B", null);
        modrinth.version("b1", "B").with("game_versions", List.of("1.20.1"));
        put(serverMods, "a1");
        put(clientMods, "b1");
        assertEquals(
                List.of("catalog.sync.other-version", "catalog.sync.incompatible"),
                sync.plan(server, client).notices().stream().map(InstallPlan.Notice::key).toList()
        );
    }

    @ParameterizedTest
    @CsvSource({"minecraftforge/forge/1.21.1-52.1.22, Forge, forge", "neoforged/neoforge/21.1.268, NeoForge, neoforge"})
    void addsModsForLoaderOfServer(String version, String title, String loader) throws Exception {
        Path files = Files.createDirectory(directory.resolve("forge"));
        serverMods = Files.createDirectory(files.resolve("mods"));
        server = new ServerManager(AppStorage.inHome(directory), Configuration.defaults()).add(ServerProfile.create(
                title, ModTargetTest.forge(files, version)));
        modrinth.version("a1", "A").with("loaders", List.of(loader)).needs("required", "B", null);
        modrinth.version("b1", "B").with("loaders", List.of(loader)).with("environment", "client_only");
        modrinth.version("b2", "B").with("environment", "client_only");
        modrinth.version("c1", "C");
        put(serverMods, "a1");
        put(clientMods, "c1");

        Plan plan = sync.plan(server, client);
        assertEquals(
                List.of(new InstallPlan.Notice("catalog.sync.other-version", List.of(title, "1.21.1", "Mod C"))),
                plan.notices()
        );
        sync.apply(
                server, plan, plan.items(), value -> {
                }
        );
        assertEquals(List.of("B-b1.jar", "a1.jar", "c1.jar"), ModFolderTest.names(clientMods));
    }

    @Test
    void keepsLibrariesOfFabricAndQuiltApart() throws Exception {
        useQuilt();
        modrinth.version("f1", QuiltLibraries.FABRIC_API);
        modrinth.version("q1", QuiltLibraries.QUILTED_FABRIC_API).with("loaders", List.of("quilt"));
        modrinth.version("a1", "A").needs("required", QuiltLibraries.FABRIC_API, null);
        put(serverMods, "a1");
        put(serverMods, "q1");
        put(clientMods, "f1");

        Plan plan = sync.plan(server, client);
        assertEquals(List.of(), plan.notices());
        assertEquals(2, plan.items().size());
        assertEquals(Set.of(QuiltLibraries.QUILTED_FABRIC_API), item(plan, "Mod A").requires());
        Item library = item(plan, "Mod " + QuiltLibraries.QUILTED_FABRIC_API);
        assertEquals(State.CONFLICT, library.state());
        sync.apply(
                server, plan, plan.items(), value -> {
                }
        );
        assertEquals(List.of("a1.jar", "q1.jar"), ModFolderTest.names(clientMods));
    }

    @Test
    void usesLibraryOfQuiltInClient() throws Exception {
        useQuilt();
        modrinth.version("f1", QuiltLibraries.FABRIC_API);
        modrinth.version("q1", QuiltLibraries.QUILTED_FABRIC_API).with("loaders", List.of("quilt"));
        modrinth.version("a1", "A").needs("required", QuiltLibraries.FABRIC_API, null);
        put(serverMods, "a1");
        put(clientMods, "q1");
        assertEquals(List.of("Mod A"), sync.plan(server, client).items().stream().map(Item::title).toList());
    }

    @Test
    void doesNotAddLibraryOfQuiltNextToFabric() throws Exception {
        useQuilt();
        modrinth.version("f1", QuiltLibraries.FABRIC_API);
        modrinth.version("q1", QuiltLibraries.QUILTED_FABRIC_API).with("loaders", List.of("quilt"));
        modrinth.version("a1", "A").needs("required", "B", null);
        modrinth.version("b1", "B").with("environment", "client_only")
                .needs("required", QuiltLibraries.QUILTED_FABRIC_API, null);
        put(serverMods, "a1");
        put(serverMods, "f1");
        Plan plan = sync.plan(server, client);
        assertEquals(
                Set.of("Mod A", "Mod B", "Mod " + QuiltLibraries.FABRIC_API),
                plan.items().stream().map(Item::title).collect(Collectors.toSet())
        );
        assertEquals(List.of("catalog.sync.dependency"), plan.notices().stream().map(InstallPlan.Notice::key).toList());
    }

    private void useQuilt() throws Exception {
        Path files = Files.createDirectory(directory.resolve("quilt"));
        serverMods = Files.createDirectory(files.resolve("mods"));
        server = new ServerManager(AppStorage.inHome(directory), Configuration.defaults()).add(ServerProfile.create(
                "Quilt", ModTargetTest.quilt(files, "1.21.1")));
    }

    @Test
    void findsModsFolder() throws Exception {
        modrinth.version("a1", "A");
        put(serverMods, "a1");
        assertEquals(clientMods.toRealPath(), sync.plan(server, clientMods).folder());
        Path instance = Files.createDirectory(directory.resolve("instance"));
        Path game = Files.createDirectory(instance.resolve("minecraft"));
        Plan plan = sync.plan(server, instance);
        assertEquals(game.toRealPath().resolve("mods"), plan.folder());
        assertEquals("catalog.sync.no-folder", plan.notices().get(0).key());
        sync.apply(
                server, plan, plan.items(), value -> {
                }
        );
        assertEquals(List.of("a1.jar"), ModFolderTest.names(game.resolve("mods")));

        assertProblem("error.sync.server-folder", () -> sync.plan(server, serverMods));
        assertProblem("error.sync.server-folder", () -> sync.plan(server, directory.resolve("server")));
        assertProblem("error.sync.folder", () -> sync.plan(server, directory.resolve("missing")));
    }

    private static Item item(Plan plan, String title) {
        return plan.items().stream().filter(item -> item.title().equals(title)).findFirst().orElseThrow();
    }

    private static void put(Path folder, String id) throws IOException {
        Files.writeString(folder.resolve(id + ".jar"), "content of " + id);
    }

    private static void assertProblem(String key, Executable action) {
        assertEquals(key, assertThrows(UserException.class, action).key());
    }
}
