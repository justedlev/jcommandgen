package io.github.justedlev.spawnkeeper;

import io.github.justedlev.spawnkeeper.files.AppStorage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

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
        List<Path> files = AppStorage.inHome(directory).configurationFiles();
        assertEquals(new Configuration.Loaded(Configuration.defaults(), List.of()), Configuration.load(files));
        assertTrue(files.stream().noneMatch(Files::exists));
    }

    @Test
    void changesOnlyGivenValues() {
        Configuration.Loaded loaded = parseProperties("# Slow disk\r\nbackup.save-timeout-seconds = 300 \r\n");
        assertEquals(List.of(), loaded.problems());
        assertEquals(Duration.ofMinutes(5), loaded.configuration().saveTimeout());
        assertEquals(Configuration.defaults().stallTimeout(), loaded.configuration().stallTimeout());
    }

    @Test
    void readsFileInPortableFolder() throws Exception {
        List<Path> files = AppStorage.portable(directory).configurationFiles();
        Path data = directory.toAbsolutePath().resolve("data");
        assertEquals(
                List.of(
                        data.resolve("spawnkeeper.properties"), data.resolve("spawnkeeper.yml"),
                        data.resolve("spawnkeeper.yaml")
                ), files
        );
        Path file = files.getFirst();
        Files.createDirectories(file.getParent());
        // Some Windows editors begin a file with this character.
        Files.writeString(file, "\uFEFFconsole.lines=100000\n");
        Configuration.Loaded loaded = Configuration.load(files);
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
        Configuration.Loaded loaded = parseProperties(line + "\nlog.files=5\n");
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
        Configuration.Loaded loaded = parseProperties("logging.level=" + value + "\n");
        assertEquals(List.of(), loaded.problems());
        assertEquals(Configuration.LogLevel.DEBUG, loaded.configuration().logLevel());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "secret", "SEVERE", "INFO,DEBUG", "1"})
    void usesDefaultForWrongLogLevel(String value) {
        Configuration.Loaded loaded = parseProperties("logging.level=" + value + "\n");
        assertEquals(
                List.of("spawnkeeper.properties: logging.level must be ERROR, WARN, INFO, or DEBUG, "
                        + "so the default is used"), loaded.problems()
        );
        assertEquals(Configuration.LogLevel.INFO, loaded.configuration().logLevel());
    }

    @Test
    void readsOldNamesOfLogSettings() {
        Configuration.Loaded old = parseProperties("log.level=DEBUG\nlog.files=5\nlog.file-size-kb=64\n");
        assertEquals(List.of(), old.problems());
        assertEquals(Configuration.LogLevel.DEBUG, old.configuration().logLevel());
        assertEquals(5, old.configuration().logFiles());
        assertEquals(64 * 1024, old.configuration().logFileSize());
        Configuration.Loaded both = parseProperties("log.level=DEBUG\nlogging.level=WARN\n");
        assertEquals(Configuration.LogLevel.WARN, both.configuration().logLevel());
    }

    @Test
    void reportsUnknownKeys() {
        Configuration.Loaded loaded = parseProperties("console.line=200\n");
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
        Configuration.Loaded damaged = parseProperties("logging.files=5\nconsole.lines=\\uZZZZ\n");
        assertEquals(Configuration.defaults(), damaged.configuration());
        assertEquals(1, damaged.problems().size());
    }

    /**
     * Other addresses are added to these. Without the slash, the last part would be lost.
     */
    @Test
    void addsMissingSlashToServices() {
        Configuration changed = parseProperties("service.modrinth.url=https://example.org/api/v2").configuration();
        assertEquals(URI.create("https://example.org/api/v2/search"), changed.modrinth().resolve("search"));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                    "# Slow disk\r\nbackup:\r\n  save-timeout-seconds: 300\r\nconsole:\r\n  lines: 10000\r\n",
                    "\uFEFFbackup.save-timeout-seconds: 300\nconsole.lines: '10000'\n",
                    "backup.save-timeout-seconds: 300\nbackup:\n  # Nothing\nconsole: {lines: \"10000\"}",
                    "---\nbackup: {save-timeout-seconds: 300}\nconsole:\n  lines: !!str 10000\n..."
            }
    )
    void readsYaml(String text) {
        Configuration.Loaded loaded = parseYaml(text);
        assertEquals(List.of(), loaded.problems());
        assertEquals(Duration.ofMinutes(5), loaded.configuration().saveTimeout());
        assertEquals(10_000, loaded.configuration().consoleLines());
        assertEquals(Configuration.defaults().stallTimeout(), loaded.configuration().stallTimeout());
    }

    @Test
    void joinsNamesWithDotsInYaml() {
        Configuration.Loaded loaded = parseYaml("""
                service:
                  paper.url: https://example.org/paper
                  forge-promotions:
                    url: https://example.org/forge.json
                logging:
                  level: debug
                """);
        assertEquals(List.of(), loaded.problems());
        assertEquals(URI.create("https://example.org/paper/"), loaded.configuration().paper());
        assertEquals(URI.create("https://example.org/forge.json"), loaded.configuration().forgePromotions());
        assertEquals(Configuration.LogLevel.DEBUG, loaded.configuration().logLevel());
    }

    @ParameterizedTest
    @ValueSource(
            strings = {"", "\uFEFF", "\n \n", "# console:\n#   lines: 200\n", "---\n", "{}",
                    "console:\n  # lines: 200\n"}
    )
    void acceptsYamlWithoutSettings(String text) {
        assertEquals(new Configuration.Loaded(Configuration.defaults(), List.of()), parseYaml(text));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {"", "null", "secret", "true", "99", "200.5", "2_00", "[200]", "[{secret: 200}]", "{}",
                    "{secret: 200}", "{secret: {secret: 200}}", "!!binary c2VjcmV0", "*secret",
                    "|\n    secret\n    200"}
    )
    void reportsWrongYamlValuesAndUsesDefaults(String value) {
        Configuration.Loaded loaded = parseYaml("console:\n  lines: " + value + "\nlogging:\n  files: 5\n");
        assertEquals(
                List.of("spawnkeeper.yml: console.lines must be a whole number from 100 to 100000, "
                        + "so the default is used"), loaded.problems()
        );
        assertEquals(Configuration.defaults().consoleLines(), loaded.configuration().consoleLines());
        assertEquals(5, loaded.configuration().logFiles());
    }

    @Test
    void reportsUnknownNamesInYaml() {
        Configuration.Loaded loaded = parseYaml("""
                console: 200
                service: [secret]
                server:
                  automatic-restart: 5
                other:
                  secret: {secret: [secret]}
                log.files: 5
                logging:
                  files: 6
                """);
        assertEquals(
                List.of(
                        "spawnkeeper.yml: unknown setting console", "spawnkeeper.yml: unknown setting log.files",
                        "spawnkeeper.yml: unknown setting other",
                        "spawnkeeper.yml: unknown setting server.automatic-restart",
                        "spawnkeeper.yml: unknown setting service"
                ), loaded.problems()
        );
        assertEquals(6, loaded.configuration().logFiles());
    }

    @ParameterizedTest
    @ValueSource(
            strings = {"console:\n  lines: 200\n  lines: 300\n", "console:\n  lines: 200\nconsole.lines: 300\n",
                    "console:\n  lines: 200\nconsole:\n  lines: 200\n", "console.lines: 200\nconsole.lines: [300]\n"}
    )
    void usesDefaultForRepeatedYamlNames(String text) {
        Configuration.Loaded loaded = parseYaml(text + "logging.files: 5\n");
        assertEquals(
                List.of("spawnkeeper.yml: console.lines appears more than once, so the default is used"),
                loaded.problems()
        );
        assertEquals(Configuration.defaults().consoleLines(), loaded.configuration().consoleLines());
        assertEquals(5, loaded.configuration().logFiles());
    }

    @ParameterizedTest
    @MethodSource
    void usesDefaultsIfYamlIsDamaged(String text) {
        assertEquals(
                new Configuration.Loaded(
                        Configuration.defaults(), List.of("spawnkeeper.yml is damaged, so the defaults are used")
                ), parseYaml(text)
        );
    }

    static List<String> usesDefaultsIfYamlIsDamaged() {
        return List.of(
                "logging.files: 5\nconsole:\n\tlines: secret\n", "logging.files: 5\nconsole: [secret",
                "logging.files: 5\nconsole: 'secret", "logging.files: 5\n? [secret]\n: 200\n",
                "logging.files: 5\nconsole.lines: \"\\UFFFFFFFF\"\n", "logging.files: 5\nconsole: \u0000\n",
                "logging.files: 5\n---\nconsole.lines: 200\n", "secret", "- secret",
                "logging.files: 5\nother: " + "[".repeat(100_000), "{a: ".repeat(100_000)
        );
    }

    /**
     * Each level refers to the previous one several times, so expanding them would fill the memory.
     */
    @Test
    void doesNotExpandYamlAliases() {
        String levels = IntStream.range(1, 100)
                .mapToObj(level -> "a" + level + ": &a" + level + " [" + ("*a" + (level - 1) + ",").repeat(9) + "]\n")
                .collect(Collectors.joining());
        Configuration.Loaded loaded = parseYaml("a0: &a0 200\n" + levels + "console.lines: *a99\nlogging.files: 5\n");
        assertEquals(101, loaded.problems().size());
        assertEquals(Configuration.defaults().consoleLines(), loaded.configuration().consoleLines());
        assertEquals(5, loaded.configuration().logFiles());
    }

    @ParameterizedTest
    @ValueSource(strings = {"spawnkeeper.properties", "spawnkeeper.yml"})
    void doesNotReadVeryLargeFile(String name) throws Exception {
        Path file = Files.writeString(directory.resolve(name), "#" + " ".repeat(1024 * 1024));
        assertEquals(
                new Configuration.Loaded(
                        Configuration.defaults(), List.of(name + " is too large, so the defaults are used")
                ), Configuration.load(file)
        );
    }

    @Test
    void usesOnlyFirstFile() throws Exception {
        List<Path> files = AppStorage.portable(directory).configurationFiles();
        Files.createDirectories(files.getFirst().getParent());
        Files.writeString(files.get(2), "console.lines: 300\n");
        assertEquals(300, Configuration.load(files).configuration().consoleLines());
        assertEquals(List.of(), Configuration.load(files).problems());

        Files.writeString(files.get(1), "console.lines: 200\n");
        assertEquals(200, Configuration.load(files).configuration().consoleLines());
        assertEquals(
                List.of("spawnkeeper.yaml is not used, because spawnkeeper.yml exists too"),
                Configuration.load(files).problems()
        );

        Files.writeString(files.get(0), "console.lines=many\n");
        assertEquals(Configuration.defaults(), Configuration.load(files).configuration());
        assertEquals(
                List.of(
                        "spawnkeeper.yml is not used, because spawnkeeper.properties exists too",
                        "spawnkeeper.yaml is not used, because spawnkeeper.properties exists too",
                        "spawnkeeper.properties: console.lines must be a whole number from 100 to 100000, "
                                + "so the default is used"
                ), Configuration.load(files).problems()
        );
        assertEquals("console.lines: 200\n", Files.readString(files.get(1)));
    }

    private static Configuration.Loaded parseProperties(String text) {
        return Configuration.parse("spawnkeeper.properties", text);
    }

    private static Configuration.Loaded parseYaml(String text) {
        return Configuration.parse("spawnkeeper.yml", text);
    }
}
