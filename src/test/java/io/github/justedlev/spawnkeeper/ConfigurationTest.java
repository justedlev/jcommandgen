package io.github.justedlev.spawnkeeper;

import io.github.justedlev.spawnkeeper.files.AppStorage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfigurationTest {

    @TempDir
    Path directory;

    /**
     * These are the values that the application had before they could be changed.
     */
    @Test
    void hasDefaults() {
        assertEquals(
                new Configuration(
                        URI.create("https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"),
                        URI.create("https://fill.papermc.io/"),
                        URI.create("https://api.purpurmc.org/"),
                        URI.create("https://meta.fabricmc.net/"),
                        URI.create("https://meta.quiltmc.org/"),
                        URI.create("https://maven.minecraftforge.net/"),
                        URI.create("https://files.minecraftforge.net/net/minecraftforge/forge/promotions_slim.json"),
                        URI.create("https://maven.neoforged.net/releases/"),
                        URI.create("https://api.modrinth.com/v2/"),
                        URI.create("https://api.github.com/repos/justedlev/spawnkeeper/releases?per_page=20"),
                        Duration.ofSeconds(30), Duration.ofSeconds(15), Duration.ofSeconds(60), Duration.ofHours(1),
                        3, Duration.ofMinutes(10), 5000, Duration.ofSeconds(1), Duration.ofSeconds(10),
                        1024 * 1024, 2, Configuration.LogLevel.INFO
                ), Configuration.defaults()
        );
    }

    @Test
    void worksWithoutFile() throws Exception {
        Path file = AppStorage.inHome(directory).configurationFile();
        assertEquals(new Configuration.Loaded(Configuration.defaults(), List.of()), Configuration.load(file));
        assertFalse(Files.exists(file));
    }

    @Test
    void changesOnlyGivenValues() {
        Configuration.Loaded loaded = Configuration.parse("# Slow disk\r\nbackup.save-timeout-seconds = 300 \r\n");
        assertEquals(List.of(), loaded.problems());
        assertEquals(Duration.ofMinutes(5), loaded.configuration().saveTimeout());
        assertEquals(Configuration.defaults().stallTimeout(), loaded.configuration().stallTimeout());
    }

    @Test
    void readsFileInPortableFolder() throws Exception {
        Path file = AppStorage.portable(directory).configurationFile();
        assertEquals(directory.toAbsolutePath().resolve("data/spawnkeeper.properties"), file);
        Files.createDirectories(file.getParent());
        // Some Windows editors begin a file with this character.
        Files.writeString(file, "\uFEFFconsole.lines=100000\n");
        Configuration.Loaded loaded = Configuration.load(file);
        assertEquals(List.of(), loaded.problems());
        assertEquals(100_000, loaded.configuration().consoleLines());
    }

    @ParameterizedTest
    @ValueSource(
            strings = {"console.lines=99", "console.lines=100001", "console.lines=many", "console.lines=",
                    "console.lines=99999999999", "server.automatic-restarts=-1", "service.paper.url=http://fill.papermc.io/",
                    "service.paper.url=file:///secret", "service.paper.url=https:/secret",
                    "service.paper.url=https://a b/secret", "service.paper.url="}
    )
    void reportsWrongValuesAndUsesDefaults(String line) {
        Configuration.Loaded loaded = Configuration.parse(line + "\nlog.files=5\n");
        assertEquals(1, loaded.problems().size());
        String problem = loaded.problems().get(0);
        assertTrue(problem.contains(line.substring(0, line.indexOf('='))), problem);
        // The log can become public.
        assertFalse(problem.contains("secret"), problem);
        assertEquals(5, loaded.configuration().logFiles());
        assertEquals(Configuration.defaults().consoleLines(), loaded.configuration().consoleLines());
        assertEquals(Configuration.defaults().automaticRestarts(), loaded.configuration().automaticRestarts());
        assertEquals(Configuration.defaults().paper(), loaded.configuration().paper());
    }

    @ParameterizedTest
    @ValueSource(strings = {"DEBUG", "debug", " Debug "})
    void readsLogLevel(String value) {
        Configuration.Loaded loaded = Configuration.parse("logging.level=" + value + "\n");
        assertEquals(List.of(), loaded.problems());
        assertEquals(Configuration.LogLevel.DEBUG, loaded.configuration().logLevel());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "secret", "SEVERE", "INFO,DEBUG", "1"})
    void usesDefaultForWrongLogLevel(String value) {
        Configuration.Loaded loaded = Configuration.parse("logging.level=" + value + "\n");
        assertEquals(
                List.of("spawnkeeper.properties: logging.level must be ERROR, WARN, INFO, or DEBUG, "
                        + "so the default is used"), loaded.problems()
        );
        assertEquals(Configuration.LogLevel.INFO, loaded.configuration().logLevel());
    }

    @Test
    void readsOldNamesOfLogSettings() {
        Configuration.Loaded old = Configuration.parse("log.level=DEBUG\nlog.files=5\nlog.file-size-kb=64\n");
        assertEquals(List.of(), old.problems());
        assertEquals(Configuration.LogLevel.DEBUG, old.configuration().logLevel());
        assertEquals(5, old.configuration().logFiles());
        assertEquals(64 * 1024, old.configuration().logFileSize());
        Configuration.Loaded both = Configuration.parse("log.level=DEBUG\nlogging.level=WARN\n");
        assertEquals(Configuration.LogLevel.WARN, both.configuration().logLevel());
    }

    @Test
    void reportsUnknownKeys() {
        Configuration.Loaded loaded = Configuration.parse("console.line=200\n");
        assertEquals(List.of("spawnkeeper.properties: unknown setting console.line"), loaded.problems());
        assertEquals(Configuration.defaults(), loaded.configuration());
    }

    @Test
    void usesDefaultsIfFileCannotBeRead() throws Exception {
        assertEquals(Configuration.defaults(), Configuration.load(directory).configuration());
        assertEquals(1, Configuration.load(directory).problems().size());
        Path file = directory.resolve("spawnkeeper.properties");
        byte[] content = "logging.files=5\n# caf\u00e9".getBytes(StandardCharsets.ISO_8859_1);
        Files.write(file, content);
        assertEquals(1, Configuration.load(file).problems().size());
        assertArrayEquals(content, Files.readAllBytes(file));
        Configuration.Loaded damaged = Configuration.parse("logging.files=5\nconsole.lines=\\uZZZZ\n");
        assertEquals(Configuration.defaults(), damaged.configuration());
        assertEquals(1, damaged.problems().size());
    }

    /**
     * Other addresses are added to these. Without the slash, the last part would be lost.
     */
    @Test
    void addsMissingSlashToServices() {
        Configuration changed = Configuration.parse("service.modrinth.url=https://example.org/api/v2").configuration();
        assertEquals(URI.create("https://example.org/api/v2/search"), changed.modrinth().resolve("search"));
    }
}
