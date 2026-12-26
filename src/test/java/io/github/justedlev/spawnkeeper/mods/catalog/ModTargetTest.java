package io.github.justedlev.spawnkeeper.mods.catalog;

import io.github.justedlev.spawnkeeper.UserException;
import io.github.justedlev.spawnkeeper.model.ServerProfile;
import io.github.justedlev.spawnkeeper.mods.local.Loader;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ModTargetTest {

    private static final String INSTALLED = "net.fabricmc.loader.impl.launch.server.FabricServerLauncher";
    private static final String LAUNCHER = "net.fabricmc.installer.ServerLauncher";

    @TempDir
    Path directory;

    @Test
    void acceptsFabricServers() throws Exception {
        assertEquals(new ModTarget(Loader.FABRIC, "1.21.1"), ModTarget.detect(profile(launcher(directory, "1.21.1"))));
        jar("server.jar", "net.minecraft.bundler.Main", Map.of("version.json", "{\"id\":\"26.2\"}"));
        assertEquals("26.2", ModTarget.detect(profile(jar("installed.jar", INSTALLED, Map.of()))).gameVersion());
    }

    @Test
    void acceptsQuiltServers() throws Exception {
        Path launcher = quilt(directory, "1.20.1");
        assertEquals(new ModTarget(Loader.QUILT, "1.20.1"), ModTarget.detect(profile(launcher)));
        // Quilt creates this file on the first start.
        Files.writeString(directory.resolve("quilt-server-launcher.properties"), "serverJar=official.jar\n");
        assertProblem("error.catalog.unknown-version", launcher);
        jar("official.jar", "net.minecraft.bundler.Main", Map.of("version.json", "{\"id\":\"26.2\"}"));
        assertEquals("26.2", ModTarget.detect(profile(launcher)).gameVersion());
        assertProblem("error.catalog.loader", directory.resolve("server.jar"));
    }

    @Test
    void acceptsNeoForgeServers() throws Exception {
        assertEquals(
                new ModTarget(Loader.NEOFORGE, "1.21.1"),
                ModTarget.detect(profile(forge(directory, "neoforged/neoforge/21.1.77")))
        );
        // A test version for a snapshot does not tell its Minecraft version for certain.
        Path snapshot = Files.createDirectory(directory.resolve("snapshot"));
        assertProblem(
                "error.catalog.unknown-version",
                forge(snapshot, "neoforged/neoforge/26.1.0.0-alpha.2+snapshot-1")
        );
        // NeoForge for Minecraft 1.20.1 runs mods for Forge.
        Path early = Files.createDirectory(directory.resolve("early"));
        assertEquals(
                new ModTarget(Loader.FORGE, "1.20.1"),
                ModTarget.detect(profile(forge(early, "neoforged/forge/1.20.1-47.1.106")))
        );
    }

    @Test
    void acceptsForgeServers() throws Exception {
        assertEquals(
                new ModTarget(Loader.FORGE, "1.20.1"),
                ModTarget.detect(profile(forge(directory, "minecraftforge/forge/1.20.1-47.4.32")))
        );
        assertEquals(new ModTarget(Loader.FORGE, "1.20.1"), ModTarget.detect(profile(directory.resolve("run.bat"))));
        Path old = Files.writeString(directory.resolve("forge-1.16.5-36.2.34.jar"), "");
        assertEquals(new ModTarget(Loader.FORGE, "1.16.5"), ModTarget.detect(profile(old)));
    }

    /**
     * These files can remain from another server, so they do not tell what the chosen file starts.
     */
    @Test
    void doesNotGuessFromOtherFiles() throws Exception {
        Path script = forge(directory, "minecraftforge/forge/1.20.1-47.4.32");
        assertProblem("error.catalog.loader", jar("paper.jar", "io.papermc.paperclip.Main", Map.of()));
        Files.writeString(script, "java -jar paper.jar\n");
        assertProblem("error.catalog.loader", script);
    }

    @Test
    void refusesUncertainVersions() throws Exception {
        assertProblem("error.catalog.unknown-version", launcher(directory, ""));
        assertProblem("error.catalog.unknown-version", launcher(directory, "\"], [\"other"));
        Path installed = jar("installed.jar", INSTALLED, Map.of());
        assertProblem("error.catalog.unknown-version", installed);
        assertProblem("error.catalog.unknown-version", forge(directory, "minecraftforge/forge/latest"));
        jar("server.jar", "net.minecraft.bundler.Main", Map.of("version.json", "{broken"));
        assertProblem("error.catalog.unknown-version", installed);
    }

    @Test
    void refusesOtherServers() throws Exception {
        assertProblem("error.catalog.loader", jar("a.jar", "net.minecraft.bundler.Main", Map.of()));
        assertProblem("error.catalog.loader", Files.writeString(directory.resolve("damaged.jar"), "text"));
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
        return jar(
                directory.resolve("fabric.jar"), LAUNCHER,
                Map.of("install.properties", "fabric-loader-version=0.16.14\ngame-version=" + gameVersion)
        );
    }

    /**
     * Creates the files that the installer of Quilt leaves, and returns the one that starts the server.
     */
    static Path quilt(Path directory, String gameVersion) throws IOException {
        jar(
                directory.resolve("server.jar"), "net.minecraft.bundler.Main",
                Map.of("version.json", "{\"id\":\"" + gameVersion + "\"}")
        );
        return jar(
                directory.resolve("quilt-server-launch.jar"),
                "org.quiltmc.loader.impl.launch.server.QuiltServerLauncher", Map.of()
        );
    }

    /**
     * Creates the files that the installer of Forge or NeoForge leaves.
     *
     * @return the run script for Linux
     */
    static Path forge(Path directory, String version) throws IOException {
        Files.createDirectories(directory.resolve("libraries/net/" + version));
        Files.writeString(
                directory.resolve("run.bat"),
                "java @user_jvm_args.txt @libraries/net/" + version + "/win_args.txt %*\r\n"
        );
        return Files.writeString(
                directory.resolve("run.sh"),
                "java @user_jvm_args.txt @libraries/net/" + version + "/unix_args.txt \"$@\"\n"
        );
    }

    private static Path jar(Path jar, String main, Map<String, String> entries) throws IOException {
        Manifest manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        manifest.getMainAttributes().put(Attributes.Name.MAIN_CLASS, main);
        try (
                OutputStream file = Files.newOutputStream(jar);
                JarOutputStream output = new JarOutputStream(file, manifest)
        ) {
            for (Map.Entry<String, String> entry : entries.entrySet()) {
                output.putNextEntry(new JarEntry(entry.getKey()));
                output.write(entry.getValue().getBytes(StandardCharsets.UTF_8));
            }
        }
        return jar;
    }
}
