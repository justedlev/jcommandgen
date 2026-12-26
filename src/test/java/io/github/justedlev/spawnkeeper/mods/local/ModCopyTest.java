package io.github.justedlev.spawnkeeper.mods.local;

import io.github.justedlev.spawnkeeper.Configuration;
import io.github.justedlev.spawnkeeper.UserException;
import io.github.justedlev.spawnkeeper.files.AppStorage;
import io.github.justedlev.spawnkeeper.files.Eula;
import io.github.justedlev.spawnkeeper.model.ServerProfile;
import io.github.justedlev.spawnkeeper.server.FakeServer;
import io.github.justedlev.spawnkeeper.server.Server;
import io.github.justedlev.spawnkeeper.server.ServerManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

import static io.github.justedlev.spawnkeeper.mods.local.TestMods.fabric;
import static io.github.justedlev.spawnkeeper.mods.local.TestMods.write;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModCopyTest {

    @TempDir
    Path directory;
    private Path client;
    private Path serverMods;
    private Server server;

    @BeforeEach
    void setUp() throws Exception {
        client = directory.resolve("client/mods");
        Path folder = Files.createDirectories(directory.resolve("server"));
        serverMods = folder.resolve("mods");
        server = new ServerManager(AppStorage.inHome(directory.resolve("home")), Configuration.defaults())
                .add(ServerProfile.create("A", FakeServer.createJar(folder)));
    }

    @Test
    void copiesModsAndKeepsClient() throws Exception {
        List<ModFile> mods = List.of(mod("a"), mod("b"));
        Map<String, String> before = content(client);
        write(directory.resolve("server/mods/.spawnkeeper-0.part"), "left by a power failure");

        ModCopy.Result result = ModCopy.copy(server, mods);
        assertEquals(mods, result.copied());
        assertEquals(before, content(serverMods));
        assertEquals(before, content(client));
        assertFalse(server.isBusy());
    }

    @Test
    void neverReplacesServerMods() throws Exception {
        List<ModFile> mods = List.of(mod("a"), mod("b"), mod("c"));
        // The same file name, and the same mod in another file.
        write(serverMods.resolve("a.jar"), "something else");
        fabric(serverMods, "b-old.jar", "b", "0.1", "");

        ModCopy.Result result = ModCopy.copy(server, mods);
        assertEquals(List.of("c.jar"), result.copied().stream().map(ModFile::fileName).toList());
        assertEquals(List.of("a.jar", "b.jar"), result.skipped().stream().map(ModFile::fileName).toList());
        assertEquals("something else", Files.readString(serverMods.resolve("a.jar")));
        assertEquals(List.of("a.jar", "b-old.jar", "c.jar"), List.copyOf(content(serverMods).keySet()));
    }

    @Test
    void leavesNothingAfterFailure() throws Exception {
        List<ModFile> mods = List.of(mod("a"), mod("b"));
        Files.delete(client.resolve("b.jar"));
        assertEquals("error.mods.gone", assertThrows(UserException.class, () -> ModCopy.copy(server, mods)).key());
        assertFalse(Files.exists(serverMods));
    }

    @Test
    void removesFinishedFilesAfterFailure() throws Exception {
        List<ModFile> mods = List.of(mod("a"), mod("b"));
        write(serverMods.resolve("b.jar"), "added meanwhile");
        assertEquals(
                "error.mods.exists",
                assertThrows(UserException.class, () -> ModCopy.copyAll(serverMods, mods)).key()
        );
        assertEquals(Map.of("b.jar", "added meanwhile"), content(serverMods));

        // A folder cannot be read as a file.
        Files.delete(client.resolve("b.jar"));
        Files.createDirectory(client.resolve("b.jar"));
        Files.delete(serverMods.resolve("b.jar"));
        assertThrows(IOException.class, () -> ModCopy.copyAll(serverMods, mods));
        assertEquals(Map.of(), content(serverMods));
    }

    @Test
    void refusesRunningOrReservedServer() throws Exception {
        List<ModFile> mods = List.of(mod("a"));
        server.whileStopped(() -> {
            assertTrue(server.isBusy());
            assertEquals(
                    "error.server.busy",
                    assertThrows(UserException.class, () -> ModCopy.copy(server, mods)).key()
            );
            assertEquals("error.server.busy", assertThrows(UserException.class, server::start).key());
            return null;
        });
        Eula.setAccepted(directory.resolve("server"), true);
        server.start();
        try {
            assertEquals(
                    "error.server.running",
                    assertThrows(UserException.class, () -> ModCopy.copy(server, mods)).key()
            );
        } finally {
            server.process().kill();
            while (server.process().state().isActive()) {
                Thread.sleep(20);
            }
        }
        assertFalse(Files.exists(serverMods));
        assertFalse(server.isBusy());
    }

    private ModFile mod(String id) throws IOException {
        return ModReader.read(fabric(client, id, "\"environment\": \"*\""), Loader.FABRIC);
    }

    private static Map<String, String> content(Path folder) throws IOException {
        Map<String, String> content = new TreeMap<>();
        try (Stream<Path> files = Files.list(folder)) {
            for (Path file : files.toList()) {
                content.put(file.getFileName().toString(), Files.readString(file, StandardCharsets.ISO_8859_1));
            }
        }
        return content;
    }
}
