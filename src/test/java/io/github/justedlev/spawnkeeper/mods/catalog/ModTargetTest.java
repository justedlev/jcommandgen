package io.github.justedlev.spawnkeeper.mods.catalog;

import io.github.justedlev.spawnkeeper.UserException;
import io.github.justedlev.spawnkeeper.model.ServerProfile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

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

    @TempDir
    Path directory;

    @Test
    void acceptsFabricServers() throws Exception {
        assertEquals("1.21.1", ModTarget.detect(profile(launcher(directory, "1.21.1"))).gameVersion());
        jar("server.jar", "net.minecraft.bundler.Main", Map.of("version.json", "{\"id\":\"26.2\"}"));
        assertEquals("26.2", ModTarget.detect(profile(jar("installed.jar", INSTALLED, Map.of()))).gameVersion());
    }

    @Test
    void refusesUncertainVersions() throws Exception {
        assertProblem("error.catalog.unknown-version", launcher(directory, ""));
        assertProblem("error.catalog.unknown-version", launcher(directory, "\"], [\"other"));
        Path installed = jar("installed.jar", INSTALLED, Map.of());
        assertProblem("error.catalog.unknown-version", installed);
        jar("server.jar", "net.minecraft.bundler.Main", Map.of("version.json", "{broken"));
        assertProblem("error.catalog.unknown-version", installed);
    }

    @Test
    void refusesOtherServers() throws Exception {
        assertProblem("error.catalog.not-fabric", jar("a.jar", "net.minecraft.bundler.Main", Map.of()));
        assertProblem("error.catalog.not-fabric",
                jar("b.jar", "org.quiltmc.loader.impl.launch.server.QuiltServerLauncher", Map.of()));
        assertProblem("error.catalog.not-fabric", Files.writeString(directory.resolve("damaged.jar"), "text"));
        assertProblem("error.jar.missing", directory.resolve("missing.jar"));
    }

    private static ServerProfile profile(Path jar) {
        return ServerProfile.create("Test", jar);
    }

    private static void assertProblem(String key, Path jar) {
        assertEquals(key, assertThrows(UserException.class, () -> ModTarget.detect(profile(jar))).key());
    }

    private Path jar(String name, String main, Map<String, String> entries) throws IOException {
        return jar(directory.resolve(name), main, entries);
    }

    static Path launcher(Path directory, String gameVersion) throws IOException {
        return jar(directory.resolve("fabric.jar"), LAUNCHER,
                Map.of("install.properties", "fabric-loader-version=0.16.14\ngame-version=" + gameVersion));
    }

    private static Path jar(Path jar, String main, Map<String, String> entries) throws IOException {
        Manifest manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        manifest.getMainAttributes().put(Attributes.Name.MAIN_CLASS, main);
        try (OutputStream file = Files.newOutputStream(jar); JarOutputStream output = new JarOutputStream(file, manifest)) {
            for (Map.Entry<String, String> entry : entries.entrySet()) {
                output.putNextEntry(new JarEntry(entry.getKey()));
                output.write(entry.getValue().getBytes(StandardCharsets.UTF_8));
            }
        }
        return jar;
    }

}
