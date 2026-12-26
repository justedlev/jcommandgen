package io.github.justedlev.spawnkeeper.files;

import io.github.justedlev.spawnkeeper.UserException;
import io.github.justedlev.spawnkeeper.model.ServerProfile;
import io.github.justedlev.spawnkeeper.server.LaunchCommand;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ForgeFilesTest {

    private static final String FORGE = "net/minecraftforge/forge/1.20.1-47.4.32";
    private static final String FORGE_WITH_SHIM = "net/minecraftforge/forge/1.21.1-52.1.22";
    private static final String EARLY_NEOFORGE = "net/neoforged/forge/1.20.1-47.1.106";
    private static final String NEOFORGE = "net/neoforged/neoforge/21.1.268";

    @TempDir
    Path directory;

    @ParameterizedTest
    @ValueSource(strings = {FORGE, FORGE_WITH_SHIM, EARLY_NEOFORGE, NEOFORGE})
    void findsArgumentFilesOfBothSystems(String version) throws Exception {
        install(directory, version);
        for (String script : ForgeFiles.RUN_SCRIPTS) {
            assertEquals(
                    "libraries/" + version + "/unix_args.txt",
                    ForgeFiles.argumentFile(directory, script, false)
            );
            assertEquals("libraries/" + version + "/win_args.txt", ForgeFiles.argumentFile(directory, script, true));
        }
    }

    @Test
    void startsTheVersionInstalledLast() throws Exception {
        install(directory, FORGE);
        Files.writeString(directory.resolve("user_jvm_args.txt"), "-XX:+UseZGC\n");
        install(directory, FORGE_WITH_SHIM);
        assertEquals(
                "libraries/" + FORGE_WITH_SHIM + "/unix_args.txt",
                ForgeFiles.argumentFile(directory, "run.sh", false)
        );
        assertTrue(Files.exists(directory.resolve("libraries/" + FORGE + "/unix_args.txt")));
    }

    @Test
    void readsEditedScripts() throws Exception {
        install(directory, FORGE);
        install(directory, NEOFORGE);
        Files.writeString(
                directory.resolve("run.sh"), "#java @libraries/" + FORGE + "/unix_args.txt\n"
                        + "/opt/java -Xmx9G @\"libraries/" + NEOFORGE + "/unix_args.txt\" nogui # caf\u00E9\n"
        );
        assertEquals(
                "libraries/" + NEOFORGE + "/unix_args.txt",
                ForgeFiles.argumentFile(directory, "run.sh", false)
        );
        Files.writeString(
                directory.resolve("run.bat"), "@REM java @libraries/" + FORGE + "/win_args.txt\r\n"
                        + "java @libraries\\" + NEOFORGE.replace('/', '\\') + "\\win_args.txt %*\r\n"
        );
        assertEquals("libraries/" + NEOFORGE + "/win_args.txt", ForgeFiles.argumentFile(directory, "run.bat", true));
    }

    @Test
    void replacingTheRunScriptWithAStartScriptKeepsItRecognizable() throws Exception {
        install(directory, NEOFORGE);
        for (String script : ForgeFiles.RUN_SCRIPTS) {
            StartScript.write(profile("run.sh", "", ""), directory.resolve(script));
            assertEquals(
                    "libraries/" + NEOFORGE + "/unix_args.txt",
                    ForgeFiles.argumentFile(directory, script, false)
            );
        }
    }

    @Test
    void choosesTheFileToStart() throws Exception {
        Path vanilla = Files.createFile(directory.resolve("server.jar"));
        Path old = Files.createFile(directory.resolve("forge-1.16.5-36.2.42.jar"));
        Path installer = Files.createFile(directory.resolve("forge-1.21.1-52.1.22-installer.jar"));
        assertEquals(installer, ForgeFiles.serverFile(installer));

        install(directory, FORGE_WITH_SHIM);
        assertEquals(vanilla, ForgeFiles.serverFile(vanilla));
        assertEquals(old, ForgeFiles.serverFile(old));
        Path script = directory.resolve("run.sh");
        assertEquals(directory.resolve("run.bat"), ForgeFiles.serverFile(directory.resolve("run.bat")));
        assertEquals(script, ForgeFiles.serverFile(installer));
        assertEquals(script, ForgeFiles.serverFile(directory.resolve("forge-1.21.1-52.1.22-shim.jar")));
    }

    @Test
    void explainsFilesThatCannotStart() throws Exception {
        Path script = Files.writeString(directory.resolve("run.sh"), "java -jar paper.jar\n");
        assertEquals(
                "error.forge.script",
                assertThrows(UserException.class, () -> ForgeFiles.serverFile(script)).key()
        );
        assertEquals(
                "error.forge.script",
                assertThrows(UserException.class, () -> LaunchCommand.of(profile("run.sh", "", ""))).key()
        );
        install(directory, FORGE);
        Files.delete(directory.resolve("libraries/" + FORGE + "/win_args.txt"));
        assertEquals(
                "error.forge.incomplete",
                assertThrows(UserException.class, () -> LaunchCommand.of(profile("run.sh", "", ""), true)).key()
        );
    }

    @Test
    void placesSettingsBetweenTheArgumentFiles() throws Exception {
        install(directory, NEOFORGE);
        List<String> command = LaunchCommand.of(profile("run.bat", "-XX:+UseZGC", "--port 1"), false);
        assertEquals("@user_jvm_args.txt", command.get(1));
        assertEquals(List.of("-Xms512M", "-Xmx600M"), command.subList(2, 4));
        assertEquals(
                List.of("-XX:+UseZGC", "@libraries/" + NEOFORGE + "/unix_args.txt", "nogui", "--port", "1"),
                command.subList(command.size() - 5, command.size())
        );
        assertFalse(command.contains("-jar"));

        // Java refuses to start if an argument file does not exist.
        Files.delete(directory.resolve("user_jvm_args.txt"));
        assertEquals("-Xms512M", LaunchCommand.of(profile("run.sh", "", "")).get(1));
    }

    @Test
    void scriptsUseTheFileOfTheirSystem() throws Exception {
        install(directory, FORGE);
        ServerProfile profile = profile("run.sh", "", "");
        assertTrue(StartScript.shell(profile).endsWith(" '@libraries/" + FORGE + "/unix_args.txt' 'nogui'\n"));
        assertTrue(StartScript.batch(profile)
                .endsWith(" \"@libraries/" + FORGE + "/win_args.txt\" \"nogui\"\r\npause\r\n"));
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|', value = {
            "''                                        | 1024 | 2048",
            "# -Xmx4G                                  | 1024 | 2048",
            "-Xmx4G                                    | 1024 | 4096",
            "-Xms3g                                    | 3072 | 3072",
            "-Xms2500M -XX:+UseG1GC -Xmx6G # -Xmx9G    | 2500 | 6144",
            "-Xmx2G -Xmx8388608k                       | 1024 | 8192",
            "\"-Xmx1073741824\" -Xms1G                 | 1024 | 1024",
            "-XX:InitialHeapSize=1g -XX:MaxHeapSize=3g | 1024 | 3072",
            "-Xmx100M                                  | 512  | 512",
            "-Xmx999999999999999T                      | 1024 | 2147483647"}
    )
    void takesOverMemory(String options, int min, int max) throws Exception {
        install(directory, FORGE);
        Files.writeString(directory.resolve("user_jvm_args.txt"), "# Xmx and Xms\n" + options + "\n");
        ServerProfile profile = ServerProfile.create("A", directory.resolve("run.sh"));
        assertEquals(List.of(min, max), List.of(profile.minRamMb(), profile.maxRamMb()));
        profile.validate();
        // The file has no meaning for a server that starts from a .jar.
        assertEquals(2048, ServerProfile.create("A", directory.resolve("server.jar")).maxRamMb());
    }

    /**
     * Runs the start script of this system with a real Java, which reads both argument files.
     */
    @ParameterizedTest
    @ValueSource(
            strings = {
                    "-Dother=1 -jar printer.jar",
                    "-Dother=1\n-classpath\nprinter.jar\nio.github.justedlev.spawnkeeper.files.ArgumentPrinter\n"
                            + "--fml.mcVersion 1.20.1\n"}
    )
    void javaReadsTheArgumentFiles(String arguments, @TempDir Path parent) throws Exception {
        Path server = Files.createDirectories(parent.resolve("my server"));
        install(server, FORGE);
        ArgumentPrinter.createJar(server);
        for (String file : List.of("unix_args.txt", "win_args.txt")) {
            Files.writeString(server.resolve("libraries/" + FORGE).resolve(file), arguments);
        }
        Files.writeString(server.resolve("user_jvm_args.txt"), "# -Dprinted=no\n-Dprinted=file\n-Xmx1T\n");
        ServerProfile created = ServerProfile.create("A", server.resolve("run.sh"));
        ServerProfile profile = new ServerProfile(
                "id", "A", created.directory(), created.jarName(), 512, 512, "",
                "", "--port 1", false, false, false
        );

        boolean windows = System.getProperty("os.name").startsWith("Windows");
        Path script = server.resolve(windows ? "start.cmd" : "start.sh");
        StartScript.write(profile, script);
        ProcessBuilder builder = windows
                ? new ProcessBuilder("cmd.exe", "/c", script.toString())
                : new ProcessBuilder("sh", script.toString());
        Path output = parent.resolve("output.txt");
        Process process = builder.redirectErrorStream(true).redirectOutput(output.toFile()).start();
        // Ends the "pause" command of the batch file.
        process.getOutputStream().close();
        assertTrue(process.waitFor(30, TimeUnit.SECONDS));
        List<String> printed = Files.readAllLines(output).stream().filter(line -> line.startsWith("[")).toList();
        List<String> expected = arguments.contains("--fml")
                ? List.of("[file]", "[--fml.mcVersion]", "[1.20.1]", "[nogui]", "[--port]", "[1]")
                : List.of("[file]", "[nogui]", "[--port]", "[1]");
        assertEquals(expected, printed);
    }

    private ServerProfile profile(String file, String javaArguments, String serverArguments) {
        return new ServerProfile(
                "id", "A", directory.toString(), file, 512, 600, "", javaArguments, serverArguments,
                false, false, false
        );
    }

    /**
     * Creates the files that the official installers create, except the game and its libraries.
     */
    static void install(Path directory, String version) throws IOException {
        Path files = Files.createDirectories(directory.resolve("libraries").resolve(version));
        Files.writeString(files.resolve("unix_args.txt"), "-DlibraryDirectory=libraries\n");
        Files.writeString(files.resolve("win_args.txt"), "-DlibraryDirectory=libraries\n");
        Files.writeString(
                directory.resolve("run.sh"), """
                        #!/usr/bin/env sh
                        # Add custom JVM arguments to the user_jvm_args.txt
                        java @user_jvm_args.txt @libraries/%s/unix_args.txt "$@"
                        """.formatted(version)
        );
        Files.writeString(
                directory.resolve("run.bat"), """
                        @echo off
                        REM Add custom JVM arguments to the user_jvm_args.txt
                        java @user_jvm_args.txt @libraries/%s/win_args.txt %%*
                        pause
                        """.formatted(version).replace("\n", "\r\n")
        );
        Path user = directory.resolve("user_jvm_args.txt");
        if (Files.notExists(user)) {
            Files.writeString(user, "# Uncomment the next line to set it.\n# -Xmx4G\n");
        }
    }
}
