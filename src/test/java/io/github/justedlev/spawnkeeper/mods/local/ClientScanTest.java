package io.github.justedlev.spawnkeeper.mods.local;

import io.github.justedlev.spawnkeeper.UserException;
import io.github.justedlev.spawnkeeper.model.ServerProfile;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static io.github.justedlev.spawnkeeper.mods.local.TestMods.fabric;
import static io.github.justedlev.spawnkeeper.mods.local.TestMods.fabricJson;
import static io.github.justedlev.spawnkeeper.mods.local.TestMods.fabricLog;
import static io.github.justedlev.spawnkeeper.mods.local.TestMods.fabricServer;
import static io.github.justedlev.spawnkeeper.mods.local.TestMods.files;
import static io.github.justedlev.spawnkeeper.mods.local.TestMods.forge;
import static io.github.justedlev.spawnkeeper.mods.local.TestMods.jar;
import static io.github.justedlev.spawnkeeper.mods.local.TestMods.write;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientScanTest {

    private static final String BOTH = "\"environment\": \"*\"";

    @TempDir
    Path directory;
    private Path client;
    private Path mods;
    private Path serverMods;
    private ServerProfile profile;

    @BeforeEach
    void setUp() throws IOException {
        client = directory.resolve("client");
        mods = Files.createDirectories(client.resolve("mods"));
        fabricLog(client, "1.20.1");
        profile = ServerProfile.create("A", fabricServer(directory.resolve("server"), "1.20.1"));
        serverMods = directory.resolve("server/mods");
    }

    @Test
    void groupsMods() throws Exception {
        fabric(mods, "both", BOTH);
        fabric(mods, "client", "\"environment\": \"client\"");
        fabric(mods, "unclear", "");
        fabric(serverMods, "present.jar", "present", "2.0", "");
        fabric(mods, "present", BOTH);
        write(mods.resolve("damaged.jar"), "not a zip file");
        write(mods.resolve("off.jar.disabled"), "");
        Files.createDirectories(mods.resolve("folder.jar"));

        ClientScan scan = scan();
        assertEquals(List.of("both", "client", "unclear"), ids(scan.mods()));
        assertEquals(List.of("both"), ids(scan.recommended()));
        assertEquals(List.of("damaged.jar"), scan.damaged());
        assertEquals(1, scan.existing().size());
        assertFalse(scan.existing().get(0).sameVersion());
        assertEquals(List.of(), scan.warnings());
        assertEquals(new GameSetup(Loader.FABRIC, "1.20.1"), scan.client());
    }

    @Test
    void doesNotChooseBetweenDuplicates() throws Exception {
        fabric(mods, "a-1.jar", "a", "1", BOTH);
        fabric(mods, "a-2.jar", "a", "2", BOTH);
        ClientScan scan = scan();
        assertTrue(scan.mods().stream().allMatch(scan::isDuplicate));
        assertEquals(List.of(), scan.recommended());
        assertEquals(Set.of("a mod"), CopyPlan.of(scan, scan.mods()).conflicts());
        assertEquals(Set.of(), CopyPlan.of(scan, scan.mods().subList(0, 1)).conflicts());
    }

    @Test
    void addsRequiredDependencies() throws Exception {
        fabric(mods, "a", BOTH + ", \"depends\": {\"b\": \"*\", \"on-server\": \"*\", \"packed\": \"*\"}");
        fabric(mods, "b", "\"depends\": {\"c\": \"*\", \"a\": \"*\"}");
        fabric(mods, "c", "\"depends\": {\"nowhere\": \"*\"}, \"suggests\": {\"unrelated\": \"*\"}");
        fabric(mods, "unrelated", "");
        write(
                mods.resolve("api.jar"), jar(files(
                        "META-INF/jars/packed.jar",
                        jar(files("fabric.mod.json", fabricJson("packed", "1", ""))),
                        "fabric.mod.json",
                        fabricJson("api", "1", "\"jars\": [{\"file\": \"META-INF/jars/packed.jar\"}]")
                ))
        );
        fabric(serverMods, "on-server", "");

        ClientScan scan = scan();
        CopyPlan plan = CopyPlan.of(scan, scan.recommended());
        assertEquals(List.of("a"), ids(plan.selected()));
        assertEquals(Set.of("b", "c", "api"), Set.copyOf(ids(plan.dependencies())));
        assertEquals(Map.of("nowhere", Set.of("c mod")), plan.missing());
        assertEquals(4, plan.files().size());
        assertEquals(List.of(), CopyPlan.of(scan, List.of()).files());
    }

    @Test
    void prefersModOverPackedCopy() throws Exception {
        fabric(mods, "a", BOTH + ", \"depends\": {\"lib\": \"*\"}");
        write(
                mods.resolve("aa.jar"), jar(files(
                        "META-INF/jars/lib.jar", jar(files("fabric.mod.json", fabricJson("lib", "1", ""))),
                        "fabric.mod.json", fabricJson("aa", "1", "\"jars\": [{\"file\": \"META-INF/jars/lib.jar\"}]")
                ))
        );
        fabric(mods, "z.jar", "lib", "1", "");
        ClientScan scan = scan();
        assertEquals(List.of("lib"), ids(CopyPlan.of(scan, scan.recommended()).dependencies()));
    }

    @Test
    void warnsAboutDifferentSetups() throws Exception {
        write(
                client.resolve("logs/latest.log"), "ModLauncher running: args [--launchTarget, forgeclient, "
                        + "--fml.forgeVersion, 47.2.0, --fml.mcVersion, 1.19.2, --fml.forgeGroup, net.minecraftforge]"
        );
        forge(mods, "a", "modLoader=\"javafml\"\n[[mods]]\nmodId=\"a\"\ndisplayTest=\"MATCH_VERSION\"\n");
        ClientScan scan = scan();
        assertEquals(List.of("mods.warning.loader.different", "mods.warning.version.different"), warnings(scan));
        assertEquals(List.of("Forge", "Fabric"), scan.warnings().get(0).arguments());
        assertEquals(List.of("1.19.2", "1.20.1"), scan.warnings().get(1).arguments());
        assertFalse(scan.fitsServer(scan.mods().get(0)));
        assertEquals(List.of(), scan.recommended());
    }

    @Test
    void acceptsModsOfFabricOnQuilt() throws Exception {
        Path server = directory.resolve("quilt");
        write(server.resolve("server.jar"), jar(Map.of("version.json", "{\"id\": \"1.20.1\"}")));
        write(
                server.resolve("quilt-server-launch.jar"), jar(Map.of(
                        "META-INF/MANIFEST.MF", "Manifest-Version: 1.0\r\n"
                                + "Main-Class: org.quiltmc.loader.impl.launch.server.QuiltServerLauncher\r\n\r\n"
                ))
        );
        ServerProfile quilt = ServerProfile.create("A", server.resolve("quilt-server-launch.jar"));
        fabric(mods, "a", BOTH);
        write(
                mods.resolve("b.jar"), jar(Map.of(
                        "quilt.mod.json",
                        "{\"quilt_loader\": {\"id\": \"b\"}, \"minecraft\": {\"environment\": \"*\"}}"
                ))
        );
        ClientScan scan = ClientScan.of(client, quilt);
        assertEquals(new GameSetup(Loader.QUILT, "1.20.1"), scan.server());
        assertEquals(List.of(), scan.warnings());
        assertEquals(List.of("a", "b"), ids(scan.recommended()));

        // Fabric does not load mods for Quilt.
        assertEquals(List.of("a"), ids(scan().recommended()));
        write(client.resolve("logs/latest.log"), "Loading Minecraft 1.20.1 with Quilt Loader 0.30.2");
        assertEquals(List.of("mods.warning.loader.different"), warnings(scan()));
        Files.delete(client.resolve("logs/latest.log"));
        assertEquals(Loader.QUILT, scan().client().loader());
    }

    @Test
    void warnsAboutUnknownSetups() throws Exception {
        Files.delete(client.resolve("logs/latest.log"));
        assertEquals(List.of("mods.warning.loader.client", "mods.warning.version.client"), warnings(scan()));
        fabric(mods, "a", BOTH);
        // The mods themselves show the loader, but not the exact version of the game.
        assertEquals(List.of("mods.warning.version.client"), warnings(scan()));

        write(profile.jarPath(), "not a zip file");
        assertEquals(List.of("mods.warning.loader.server", "mods.warning.version.server"), warnings(scan()));
        write(
                profile.jarPath(), jar(files(
                        "META-INF/MANIFEST.MF",
                        "Manifest-Version: 1.0\r\nMain-Class: net.minecraft.bundler.Main\r\n\r\n",
                        "version.json", "{\"id\": \"1.20.1\"}"
                ))
        );
        assertEquals("mods.warning.loader.none", warnings(scan()).get(0));
    }

    @Test
    void detectsServers() throws IOException {
        Path server = directory.resolve("other");
        write(
                server.resolve("fabric-server-launch.jar"), jar(Map.of(
                        "META-INF/MANIFEST.MF", "Manifest-Version: 1.0\r\n"
                                + "Main-Class: net.fabricmc.loader.impl.launch.server.FabricServerLauncher\r\n\r\n"
                ))
        );
        write(server.resolve("fabric-server-launcher.properties"), "serverJar=vanilla.jar");
        write(server.resolve("vanilla.jar"), jar(Map.of("version.json", "{\"id\": \"1.19.4\"}")));
        assertEquals(new GameSetup(Loader.FABRIC, "1.19.4"), detect(server, "fabric-server-launch.jar"));

        assertEquals(new GameSetup(Loader.FORGE, "1.16.5"), detect(server, "forge-1.16.5-36.2.34.jar"));
        assertEquals(GameSetup.UNKNOWN, detect(server, "start.jar"));

        Files.createDirectories(server.resolve("libraries/net/neoforged/neoforge/21.1.77"));
        Files.createDirectories(server.resolve("libraries/net/minecraft/server/1.21.1-20240808.144430"));
        Files.createDirectories(server.resolve("libraries/net/minecraft/server/1.21.1"));
        assertEquals(new GameSetup(Loader.NEOFORGE, "1.21.1"), detect(server, "start.jar"));
        Files.createDirectories(server.resolve("libraries/net/minecraftforge/forge/1.20.1-47.2.0"));
        assertEquals(GameSetup.UNKNOWN, detect(server, "start.jar"));
        Files.delete(server.resolve("libraries/net/neoforged/neoforge/21.1.77"));
        assertEquals(new GameSetup(Loader.FORGE, "1.20.1"), detect(server, "start.jar"));
    }

    @Test
    void detectsUpdatedForge() throws IOException {
        Path server = directory.resolve("forge");
        installForge(server, "minecraftforge/forge/1.20.1-47.4.32");
        installForge(server, "minecraftforge/forge/1.21.1-52.1.22");
        for (String file : List.of("run.sh", "run.bat", "start.jar")) {
            assertEquals(new GameSetup(Loader.FORGE, "1.21.1"), detect(server, file));
        }
        // A server file with a certain loader does not start the installed version.
        assertEquals(new GameSetup(Loader.FORGE, "1.16.5"), detect(server, "forge-1.16.5-36.2.34.jar"));
    }

    @Test
    void detectsUpdatedNeoForge() throws IOException {
        Path server = directory.resolve("neoforge");
        installForge(server, "minecraftforge/forge/1.20.1-47.4.32");
        installForge(server, "neoforged/forge/1.20.1-47.1.106");
        assertEquals(new GameSetup(Loader.FORGE, "1.20.1"), detect(server, "run.sh"));
        Files.createDirectories(server.resolve("libraries/net/minecraft/server/1.20.1"));
        installForge(server, "neoforged/neoforge/21.1.268");
        for (String file : List.of("run.sh", "run.bat", "start.jar")) {
            assertEquals(new GameSetup(Loader.NEOFORGE, "1.21.1"), detect(server, file));
        }
        // The only folder of Minecraft can belong to the previous version.
        installForge(server, "neoforged/neoforge/26.1.0.0-alpha.1+snapshot-1");
        assertEquals(new GameSetup(Loader.NEOFORGE, ""), detect(server, "run.sh"));
    }

    @ParameterizedTest
    @CsvSource(
            {"20.2.59, 1.20.2", "21.0.167, 1.21", "21.11.0-beta, 1.21.11", "26.1.0.5-beta, 26.1",
                    "26.1.2.130, 26.1.2", "0.25w14craftmine.3-beta, ''", "26.1.0.0-alpha.15+pre-3, ''", "26.1.5, ''"}
    )
    void derivesMinecraftVersionOfNeoForge(String version, String expected) throws IOException {
        Path server = directory.resolve("neoforge");
        installForge(server, "neoforged/neoforge/" + version);
        assertEquals(new GameSetup(Loader.NEOFORGE, expected), detect(server, "run.sh"));
    }

    @Test
    void usesLibrariesWithoutScriptOfForge() throws IOException {
        Path server = directory.resolve("forge");
        installForge(server, "minecraftforge/forge/1.20.1-47.4.32");
        write(server.resolve("run.sh"), "java -jar start.jar\n");
        // The chosen script decides, not the other one.
        write(server.resolve("run.bat"), "java @libraries/net/neoforged/neoforge/21.1.268/win_args.txt\r\n");
        assertEquals(new GameSetup(Loader.FORGE, "1.20.1"), detect(server, "run.sh"));
        Files.delete(server.resolve("run.bat"));
        assertEquals(new GameSetup(Loader.FORGE, "1.20.1"), detect(server, "start.jar"));
        Files.createDirectories(server.resolve("libraries/net/minecraftforge/forge/1.21.1-52.1.22"));
        assertEquals(GameSetup.UNKNOWN, detect(server, "run.sh"));
        assertEquals(GameSetup.UNKNOWN, detect(server, "start.jar"));
    }

    @Test
    void ignoresRunScriptNextToOtherServers() throws IOException {
        Path server = profile.directoryPath();
        installForge(server, "minecraftforge/forge/1.21.1-52.1.22");
        assertEquals(new GameSetup(Loader.FABRIC, "1.20.1"), ServerSetup.detect(profile));
        write(
                server.resolve("vanilla.jar"), jar(files(
                        "META-INF/MANIFEST.MF",
                        "Manifest-Version: 1.0\r\nMain-Class: net.minecraft.bundler.Main\r\n\r\n",
                        "version.json", "{\"id\": \"1.20.1\"}"
                ))
        );
        assertEquals(new GameSetup(Loader.NONE, "1.20.1"), detect(server, "vanilla.jar"));
    }

    @Test
    void detectsClientsOfLaunchers() throws IOException {
        Path prism = directory.resolve("prism");
        write(
                prism.resolve("mmc-pack.json"), """
                        {"components": [{"uid": "net.minecraft", "version": "1.21.1"}, {"uid": "net.neoforged"}]}"""
        );
        assertEquals(new GameSetup(Loader.NEOFORGE, "1.21.1"), ClientFolder.setup(prism.resolve(".minecraft/mods")));

        Path curseForge = directory.resolve("curseforge");
        write(
                curseForge.resolve("minecraftinstance.json"),
                "{\"gameVersion\": \"1.20.1\", \"baseModLoader\": {\"name\": \"forge-47.2.0\"}}"
        );
        assertEquals(new GameSetup(Loader.FORGE, "1.20.1"), ClientFolder.setup(curseForge.resolve("mods")));

        write(
                prism.resolve("mmc-pack.json"), """
                        {"components": [{"uid": "net.minecraft", "version": "1.20.1"}, {"uid": "net.fabricmc.intermediary"},
                         {"uid": "org.quiltmc.quilt-loader"}]}"""
        );
        assertEquals(new GameSetup(Loader.QUILT, "1.20.1"), ClientFolder.setup(prism.resolve(".minecraft/mods")));
        write(
                curseForge.resolve("minecraftinstance.json"),
                "{\"gameVersion\": \"1.20.1\", \"baseModLoader\": {\"name\": \"quilt-0.30.2\"}}"
        );
        assertEquals(new GameSetup(Loader.QUILT, "1.20.1"), ClientFolder.setup(curseForge.resolve("mods")));

        write(client.resolve("logs/latest.log"), "args [--fml.neoForgeVersion, 21.1.77, --fml.mcVersion, 1.21.1]");
        assertEquals(new GameSetup(Loader.NEOFORGE, "1.21.1"), ClientFolder.setup(mods));
    }

    @Test
    void usesTheLogIfFilesOfTheLauncherAreDamaged() throws IOException {
        write(client.resolve("minecraftinstance.json"), "{\"gameVersion\": ");
        write(directory.resolve("mmc-pack.json"), "not JSON");
        write(client.resolve("logs/latest.log"), "Loading Minecraft 1.20.1 with Fabric Loader 0.15.0");
        assertEquals(new GameSetup(Loader.FABRIC, "1.20.1"), ClientFolder.setup(mods));
    }

    @Test
    void ignoresInvalidFoldersInTheEnvironment() {
        assertEquals(
                List.of(), ClientFolder.suggestions(
                        directory.resolve("nobody"),
                        Map.of("APPDATA", "\0", "XDG_DATA_HOME", " ")
                )
        );
    }

    @Test
    void findsClientFolders() throws Exception {
        Path home = directory.resolve("home");
        Path roaming = home.resolve("AppData/Roaming");
        Path windows = Files.createDirectories(roaming.resolve(".minecraft/mods")).getParent();
        Path linux = Files.createDirectories(home.resolve(".minecraft/mods")).getParent();
        Path instance = home.resolve(".local/share/PrismLauncher/instances/Pack");
        Path instanceMods = Files.createDirectories(instance.resolve("minecraft/mods"));
        Files.createDirectories(home.resolve(".local/share/PrismLauncher/instances/Vanilla"));
        assertEquals(
                List.of(windows, instance, linux).stream().sorted().toList(),
                ClientFolder.suggestions(home, Map.of("APPDATA", roaming.toString())).stream().sorted().toList()
        );
        assertEquals(List.of(), ClientFolder.suggestions(directory.resolve("nobody"), Map.of("APPDATA", "relative")));

        assertEquals(instanceMods, ClientFolder.modsDirectory(instance));
        assertEquals(instanceMods, ClientFolder.modsDirectory(instanceMods));
        assertEquals(
                "error.mods.folder",
                assertThrows(UserException.class, () -> ClientFolder.modsDirectory(roaming.getParent())).key()
        );
    }

    @Test
    void refusesModsOfTheServerItself() throws Exception {
        fabric(serverMods, "a", BOTH);
        assertEquals(
                "error.mods.same-folder", assertThrows(
                        UserException.class,
                        () -> ClientScan.of(profile.directoryPath(), profile)
                ).key()
        );
    }

    private ClientScan scan() throws Exception {
        return ClientScan.of(client, profile);
    }

    /**
     * Replaces the scripts and keeps the files of other versions, as the installers do.
     */
    private static void installForge(Path server, String version) throws IOException {
        Files.createDirectories(server.resolve("libraries/net/" + version));
        write(
                server.resolve("run.sh"), "#!/usr/bin/env sh\n"
                        + "java @user_jvm_args.txt @libraries/net/" + version + "/unix_args.txt \"$@\"\n"
        );
        write(
                server.resolve("run.bat"), "@echo off\r\n"
                        + "java @user_jvm_args.txt @libraries/net/" + version + "/win_args.txt %*\r\n"
        );
    }

    private static GameSetup detect(Path directory, String jar) {
        return ServerSetup.detect(ServerProfile.create("A", directory.resolve(jar)));
    }

    private static List<String> ids(List<ModFile> mods) {
        return mods.stream().map(mod -> mod.ids().iterator().next()).toList();
    }

    private static List<String> warnings(ClientScan scan) {
        return scan.warnings().stream().map(GameSetup.Warning::key).toList();
    }
}
