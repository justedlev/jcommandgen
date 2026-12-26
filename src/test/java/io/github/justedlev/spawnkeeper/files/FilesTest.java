package io.github.justedlev.spawnkeeper.files;

import io.github.justedlev.spawnkeeper.UserException;
import io.github.justedlev.spawnkeeper.model.ServerProfile;
import io.github.justedlev.spawnkeeper.model.Theme;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FilesTest {

    @TempDir
    Path directory;

    @Test
    void updatesOnlyChangedProperties() throws IOException {
        Path file = Files.writeString(
                directory.resolve("server.properties"),
                "#Minecraft\nmotd=Hi \\\n  there\npvp=true\ncustom\\:key=C\\:\\\\x\n"
        );
        assertEquals("C:\\x", PropertiesFile.read(file).get("custom:key"));
        assertEquals("Hi there", PropertiesFile.read(file).get("motd"));

        PropertiesFile.update(file, Map.of("pvp", "false", "level-seed", " a\\b=Привет"));
        assertEquals(
                List.of("#Minecraft", "motd=Hi \\", "  there", "pvp=false", "custom\\:key=C\\:\\\\x"),
                Files.readAllLines(file).subList(0, 5)
        );
        assertEquals(" a\\b=Привет", PropertiesFile.read(file).get("level-seed"));
    }

    @Test
    void readsLegacyEncoding() throws IOException {
        Path file = Files.write(directory.resolve("p"), "motd=caf\u00E9\n".getBytes(StandardCharsets.ISO_8859_1));
        assertEquals("caf\u00E9", PropertiesFile.read(file).get("motd"));
    }

    @Test
    void storesEula() throws IOException {
        assertFalse(Eula.isAccepted(directory));
        Files.writeString(directory.resolve("eula.txt"), "#note\neula=false\n");
        Eula.setAccepted(directory, true);
        assertTrue(Eula.isAccepted(directory));
        assertEquals(List.of("#note", "eula=true"), Files.readAllLines(directory.resolve("eula.txt")));
    }

    @Test
    void quotesStartScripts() throws Exception {
        ServerProfile profile = new ServerProfile(
                "id", "A", "/srv/it's 100%", "my server.jar",
                1024, 2048, "/opt/java", "", "", false, true, false
        );
        String shell = StartScript.shell(profile);
        assertTrue(shell.contains("cd '/srv/it'\\''s 100%' || exit 1\n"), shell);
        assertTrue(shell.contains("'-jar' 'my server.jar' 'nogui'"), shell);
        String batch = StartScript.batch(profile);
        assertTrue(batch.contains("cd /d \"/srv/it's 100%%\"\r\n"), batch);
        assertTrue(batch.contains("\"-Xmx2048M\""), batch);
    }

    @Test
    void quotesCustomArgumentsInScripts() throws Exception {
        ServerProfile profile = new ServerProfile(
                "id", "A", "/srv", "a.jar", 1024, 2048, "/opt/java",
                "\"-Da=b & calc\" -Db=%PATH% \"-Dc=C:\\my dir\\\\\"", "it's;$(id)`id` |more >x ^&", false, false, false
        );
        String shell = StartScript.shell(profile);
        assertTrue(
                shell.endsWith(" '-Da=b & calc' '-Db=%PATH%' '-Dc=C:\\my dir\\\\' '-jar' 'a.jar' 'nogui'"
                        + " 'it'\\''s;$(id)`id`' '|more' '>x' '^&'\n"), shell
        );
        String batch = StartScript.batch(profile);
        assertTrue(
                batch.endsWith(" \"-Da=b & calc\" \"-Db=%%PATH%%\" \"-Dc=C:\\my dir\\\\\\\\\" \"-jar\" \"a.jar\""
                        + " \"nogui\" \"it's;$(id)`id`\" \"|more\" \">x\" \"^&\"\r\npause\r\n"), batch
        );
    }

    @Test
    void doesNotWriteScriptWithInvalidArguments() {
        ServerProfile profile = new ServerProfile(
                "id", "A", "/srv", "a.jar", 1024, 2048, "", "",
                "\"a\ncalc\"", false, false, false
        );
        Path file = directory.resolve("start.cmd");
        assertThrows(UserException.class, () -> StartScript.write(profile, file));
        assertFalse(Files.exists(file));
    }

    /**
     * Runs the script with the scripting language of this system and compares what Java received.
     */
    @Test
    void scriptPassesArgumentsUnchanged() throws Exception {
        boolean windows = System.getProperty("os.name").startsWith("Windows");
        ServerProfile created = ServerProfile.create("A", ArgumentPrinter.createJar(directory));
        ServerProfile profile = new ServerProfile(
                "id", "A", created.directory(), created.jarName(), 512, 512, "",
                "\"-Dprinted=a & echo b\\\" -Dother=1",
                "it's $(id) `id` %PATH% $HOME ; & | > < ^ ! C:\\dir\\ \"two words\\\" \"\" * end", false, false, false
        );
        Path script = directory.resolve(windows ? "start.cmd" : "start.sh");
        StartScript.write(profile, script);
        ProcessBuilder builder = windows
                ? new ProcessBuilder("cmd.exe", "/c", script.toString())
                : new ProcessBuilder("sh", script.toString());
        Path output = directory.resolve("output.txt");
        Process process = builder.redirectErrorStream(true).redirectOutput(output.toFile()).start();
        // Ends the "pause" command of the batch file.
        process.getOutputStream().close();
        assertTrue(process.waitFor(30, TimeUnit.SECONDS));
        List<String> printed = Files.readAllLines(output).stream().filter(line -> line.startsWith("[")).toList();
        assertEquals(
                List.of(
                        "[a & echo b\\]", "[nogui]", "[it's]", "[$(id)]", "[`id`]", "[%PATH%]", "[$HOME]", "[;]",
                        "[&]", "[|]", "[>]", "[<]", "[^]", "[!]", "[C:\\dir\\]", "[two words\\]", "[]", "[*]", "[end]"
                ), printed
        );
    }

    @Test
    void backsUpAndRestoresAllDimensions() throws Exception {
        Files.writeString(directory.resolve("server.properties"), "level-name=my world\n");
        write("my world/region/r.mca", "one");
        write("my world/session.lock", "x");
        write("my world_nether/level.dat", "nether");
        Path backup = Backups.create(directory);

        write("my world/region/r.mca", "two");
        write("my world_the_end/level.dat", "end");
        Backups.restore(directory, backup);

        assertEquals("one", Files.readString(directory.resolve("my world/region/r.mca")));
        assertFalse(Files.exists(directory.resolve("my world/session.lock")));
        assertEquals("nether", Files.readString(directory.resolve("my world_nether/level.dat")));
        assertFalse(Files.exists(directory.resolve("my world_the_end")));
        Path previous;
        try (var files = Files.list(directory.resolve("backups"))) {
            previous = files.filter(Files::isDirectory).findFirst().orElseThrow();
        }
        assertEquals("two", Files.readString(previous.resolve("my world/region/r.mca")));
        assertEquals("end", Files.readString(previous.resolve("my world_the_end/level.dat")));
    }

    @Test
    void damagedOrUnsafeArchiveLeavesWorldUntouched() throws Exception {
        write("world/level.dat", "current");
        write("backups/broken.zip", "not a zip");
        assertThrows(
                UserException.class,
                () -> Backups.restore(directory, directory.resolve("backups/broken.zip"))
        );
        Path unsafe = directory.resolve("backups/unsafe.zip");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(unsafe))) {
            zip.putNextEntry(new ZipEntry("../../evil.txt"));
        }
        assertThrows(IOException.class, () -> Backups.restore(directory, unsafe));
        assertEquals("current", Files.readString(directory.resolve("world/level.dat")));
        assertFalse(Files.exists(directory.resolve("evil.txt")));
    }

    @Test
    void deletesOnlyItsOwnLeftovers() throws Exception {
        write("world/level.dat", "current");
        write("backups/world-2026-01-02_03-04-05.zip.tmp", "partial");
        write("backups/.spawnkeeper-restore-1/world/level.dat", "partial");
        write("backups/restore-notes/keep.txt", "mine");
        write("backups/other.zip.tmp", "mine");
        Backups.create(directory);
        assertFalse(Files.exists(directory.resolve("backups/world-2026-01-02_03-04-05.zip.tmp")));
        assertFalse(Files.exists(directory.resolve("backups/.spawnkeeper-restore-1")));
        assertTrue(Files.exists(directory.resolve("backups/restore-notes/keep.txt")));
        assertTrue(Files.exists(directory.resolve("backups/other.zip.tmp")));
    }

    @Test
    void refusesWorldOutsideServer() throws IOException {
        Files.writeString(directory.resolve("server.properties"), "level-name=../other\n");
        assertEquals(
                "error.backup.level-name",
                assertThrows(UserException.class, () -> Backups.create(directory)).key()
        );
    }

    private void write(String path, String content) throws IOException {
        Path file = directory.resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }

    @Test
    void settingsAreKeptAndOlderFilesCanBeRead(@TempDir Path home) throws Exception {
        AppStorage storage = AppStorage.inHome(home);
        assertEquals(Map.of(), storage.loadSettings().shortcuts());
        assertTrue(storage.loadSettings().checkReleases());
        var settings = new AppStorage.Settings("ru", Map.of("start", "F5"), false, Theme.LIGHT, false, false);
        storage.saveSettings(settings);
        assertEquals(settings, storage.loadSettings());
        Files.writeString(home.resolve(".spawnkeeper").resolve("settings.json"), "{\"language\":\"ru\"}");
        assertEquals(new AppStorage.Settings("ru", Map.of(), true, Theme.DARK, true, true), storage.loadSettings());
        // A newer version may have more themes.
        Files.writeString(
                home.resolve(".spawnkeeper").resolve("settings.json"),
                "{\"language\":\"ru\",\"theme\":\"OCEAN\"}"
        );
        assertEquals(new AppStorage.Settings("ru", Map.of(), true, Theme.DARK, true, true), storage.loadSettings());
    }
}
