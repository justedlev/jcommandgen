package spawnkeeper.mods.catalog;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import spawnkeeper.UserException;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

import static org.junit.jupiter.api.Assertions.*;

class ModTargetTest {

    private static final String INSTALLED = "net.fabricmc.loader.impl.launch.server.FabricServerLauncher";
    private static final String LAUNCHER = "net.fabricmc.installer.ServerLauncher";
    private static final String LIBRARY = "libraries/net/fabricmc/intermediary/%s/intermediary-%1$s.jar";

    @TempDir
    Path directory;

    @Test
    void readsDownloadedLauncher() throws Exception {
        assertEquals("1.21.1", detect(LAUNCHER, "", Map.of("install.properties",
                "fabric-loader-version=0.16.14\ngame-version=1.21.1")));
        assertProblem("error.mods.unknown-version", LAUNCHER, "", Map.of());
    }

    @Test
    void readsInstalledServer() throws Exception {
        assertEquals("1.21.1", detect(INSTALLED, LIBRARY.formatted("1.21.1"), Map.of()));
        jar("server.jar", "net.minecraft.bundler.Main", "", Map.of("version.json", "{\"id\":\"1.21.1\"}"));
        assertEquals("1.21.1", detect(INSTALLED, LIBRARY.formatted("1.21.1"), Map.of()));
        // The two files belong to different versions, so neither can be trusted.
        assertProblem("error.mods.unknown-version", INSTALLED, LIBRARY.formatted("1.20.1"), Map.of());
    }

    @Test
    void readsServerWithoutIntermediary() throws Exception {
        assertProblem("error.mods.unknown-version", INSTALLED, "", Map.of());
        jar("vanilla.jar", "net.minecraft.bundler.Main", "", Map.of("version.json", "{\"id\":\"26.2 / 5dac5567\"}"));
        assertProblem("error.mods.unknown-version", INSTALLED, "", Map.of());
        Files.writeString(directory.resolve("fabric-server-launcher.properties"), "serverJar=vanilla.jar");
        assertEquals("26.2", detect(INSTALLED, "", Map.of()));
        jar("vanilla.jar", "net.minecraft.bundler.Main", "", Map.of("version.json", "{broken"));
        assertProblem("error.mods.unknown-version", INSTALLED, "", Map.of());
    }

    @Test
    void refusesOtherServers() throws Exception {
        assertProblem("error.mods.not-fabric", "net.minecraft.bundler.Main", "", Map.of());
        assertProblem("error.mods.not-fabric", "org.quiltmc.loader.impl.launch.server.QuiltServerLauncher", "",
                Map.of());
        Path damaged = Files.writeString(directory.resolve("damaged.jar"), "text");
        assertEquals("error.mods.not-fabric",
                assertThrows(UserException.class, () -> ModTarget.detect(damaged)).key());
        assertEquals("error.jar.missing", assertThrows(UserException.class,
                () -> ModTarget.detect(directory.resolve("missing.jar"))).key());
    }

    private String detect(String main, String classPath, Map<String, String> entries) throws Exception {
        return ModTarget.detect(jar("fabric.jar", main, classPath, entries)).gameVersion();
    }

    private void assertProblem(String key, String main, String classPath, Map<String, String> entries) {
        assertEquals(key, assertThrows(UserException.class, () -> detect(main, classPath, entries)).key());
    }

    private Path jar(String name, String main, String classPath, Map<String, String> entries) throws IOException {
        return jar(directory.resolve(name), main, classPath, entries);
    }

    static Path launcher(Path directory, String gameVersion) throws IOException {
        return jar(directory.resolve("fabric.jar"), LAUNCHER, "",
                Map.of("install.properties", "game-version=" + gameVersion));
    }

    private static Path jar(Path jar, String main, String classPath, Map<String, String> entries) throws IOException {
        Manifest manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        manifest.getMainAttributes().put(Attributes.Name.MAIN_CLASS, main);
        manifest.getMainAttributes().put(Attributes.Name.CLASS_PATH, classPath);
        try (OutputStream file = Files.newOutputStream(jar); JarOutputStream output = new JarOutputStream(file, manifest)) {
            for (Map.Entry<String, String> entry : entries.entrySet()) {
                output.putNextEntry(new JarEntry(entry.getKey()));
                output.write(entry.getValue().getBytes(StandardCharsets.UTF_8));
            }
        }
        return jar;
    }

}
