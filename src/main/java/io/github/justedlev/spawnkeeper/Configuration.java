package io.github.justedlev.spawnkeeper;

import lombok.RequiredArgsConstructor;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Properties;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * Technical settings that have no place in the interface. The defaults are in {@code spawnkeeper.properties} in the
 * application, which also explains each value. A file in the data folder can change some of them.
 *
 * <p>Rules that protect data or check downloads do not belong here.
 *
 * @param stableUptime after this time without a crash, the automatic restarts are counted from the beginning
 * @param logFileSize  in bytes
 * @param logLevel     the lowest level that is written to the log file
 */
public record Configuration(
        URI mojang,
        URI paper,
        URI purpur,
        URI fabric,
        URI quilt,
        URI forge,
        URI forgePromotions,
        URI neoForge,
        URI modrinth,
        URI releases,
        Duration stallTimeout,
        Duration releaseCheckTimeout,
        Duration saveTimeout,
        Duration backupRetryDelay,
        int automaticRestarts,
        Duration stableUptime,
        int consoleLines,
        Duration usageInterval,
        Duration folderTimeout,
        int logFileSize,
        int logFiles,
        LogLevel logLevel
) {

    /**
     * The files that can contain the settings of the user. Only the first one that exists is used, as in Spring Boot.
     */
    public static final List<String> FILES = List.of("spawnkeeper.properties", "spawnkeeper.yml", "spawnkeeper.yaml");

    private static final String DEFAULTS_FILE = "spawnkeeper.properties";
    /**
     * In bytes. Much more than all settings need, but a damaged file cannot use up the memory.
     */
    private static final int MAX_FILE_SIZE = 1024 * 1024;

    /**
     * The levels of the log file. Log4j has levels with the same names.
     */
    public enum LogLevel {
        ERROR, WARN, INFO, DEBUG
    }

    /**
     * @param problems why some values of the user are not used, for the log
     */
    public record Loaded(Configuration configuration, List<String> problems) {
    }

    public static Configuration defaults() {
        return new Values(DEFAULTS_FILE, new Properties(), new ArrayList<>()).configuration();
    }

    /**
     * Uses the first of these files that exists, and reports the others.
     */
    public static Loaded load(List<Path> files) {
        List<Path> existing = files.stream().filter(file -> !Files.notExists(file)).toList();
        if (existing.isEmpty()) {
            return new Loaded(defaults(), List.of());
        }
        Path used = existing.getFirst();
        Loaded loaded = load(used);
        Stream<String> ignored = existing.stream()
                .skip(1)
                .map(file -> file.getFileName() + " is not used, because " + used.getFileName() + " exists too");
        return new Loaded(loaded.configuration(), Stream.concat(ignored, loaded.problems().stream()).toList());
    }

    /**
     * Reads the file of the user, which does not have to exist. A mistake in it never prevents the start.
     */
    public static Loaded load(Path file) {
        if (Files.notExists(file)) {
            return new Loaded(defaults(), List.of());
        }
        String name = file.getFileName().toString();
        try {
            if (Files.size(file) > MAX_FILE_SIZE) {
                return new Loaded(defaults(), List.of(name + " is too large, so the defaults are used"));
            }
            return parse(name, Files.readString(file));
        } catch (IOException e) {
            return new Loaded(
                    defaults(),
                    List.of(name + " cannot be read, so the defaults are used: " + e.getClass().getSimpleName())
            );
        }
    }

    /**
     * @param file the name of the file, which decides its format
     */
    static Loaded parse(String file, String text) {
        // Some Windows editors add this invisible character, which would become part of the first key.
        String content = text.startsWith("\uFEFF") ? text.substring(1) : text;
        Properties custom = new Properties();
        List<String> problems = new ArrayList<>();
        try {
            if (file.endsWith(".yml") || file.endsWith(".yaml")) {
                YamlSettings.Result yaml = YamlSettings.read(content, Values.DEFAULTS.stringPropertyNames());
                custom = yaml.values();
                yaml.repeated().stream()
                        .map(key -> file + ": " + key + " appears more than once, so the default is used")
                        .forEach(problems::add);
            } else {
                custom.load(new StringReader(content));
                renameOldKeys(custom);
            }
        } catch (IOException | IllegalArgumentException e) {
            // Without the message of the error, which can contain lines of the file.
            return new Loaded(defaults(), List.of(file + " is damaged, so the defaults are used"));
        }
        Configuration configuration = new Values(file, custom, problems).configuration();
        return new Loaded(configuration, List.copyOf(problems));
    }

    /**
     * Until version 1.1.0, the settings of the log started with "log".
     */
    private static void renameOldKeys(Properties custom) {
        for (String name : List.of("file-size-kb", "files", "level")) {
            Object value = custom.remove("log." + name);
            if (value != null) {
                custom.putIfAbsent("logging." + name, value);
            }
        }
    }

    /**
     * Takes each value from the user if it can be used, and otherwise from the defaults.
     */
    @RequiredArgsConstructor
    private static final class Values {

        private static final Properties DEFAULTS = readDefaults();

        /**
         * The name of the file with the custom values.
         */
        private final String file;
        private final Properties custom;
        private final List<String> problems;

        private static Properties readDefaults() {
            Properties defaults = new Properties();
            try (
                    InputStream input = Configuration.class.getResourceAsStream("/" + DEFAULTS_FILE);
                    Reader reader = new InputStreamReader(input, StandardCharsets.UTF_8)
            ) {
                defaults.load(reader);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            return defaults;
        }

        private Configuration configuration() {
            new TreeSet<>(custom.stringPropertyNames()).stream()
                    .filter(key -> !DEFAULTS.containsKey(key))
                    .forEach(key -> problems.add(file + ": unknown setting " + key));
            return new Configuration(
                    address("service.mojang.url"),
                    folder("service.paper.url"),
                    folder("service.purpur.url"),
                    folder("service.fabric.url"),
                    folder("service.quilt.url"),
                    folder("service.forge.url"),
                    address("service.forge-promotions.url"),
                    folder("service.neoforge.url"),
                    folder("service.modrinth.url"),
                    address("service.releases.url"),
                    Duration.ofSeconds(number("download.stall-timeout-seconds", 1, 3600)),
                    Duration.ofSeconds(number("release-check.timeout-seconds", 1, 3600)),
                    Duration.ofSeconds(number("backup.save-timeout-seconds", 1, 3600)),
                    Duration.ofMinutes(number("backup.retry-delay-minutes", 1, 1440)),
                    number("server.automatic-restarts", 0, 100),
                    Duration.ofMinutes(number("server.stable-uptime-minutes", 1, 1440)),
                    number("console.lines", 100, 100_000),
                    Duration.ofMillis(number("usage.interval-millis", 250, 60_000)),
                    Duration.ofSeconds(number("folder.open-timeout-seconds", 1, 60)),
                    number("logging.file-size-kb", 64, 102_400) * 1024,
                    number("logging.files", 1, 20),
                    value(
                            "logging.level", "ERROR, WARN, INFO, or DEBUG",
                            text -> Optional.of(LogLevel.valueOf(text.toUpperCase(Locale.ROOT)))
                    )
            );
        }

        private int number(String key, int lowest, int highest) {
            return value(
                    key, "a whole number from " + lowest + " to " + highest, text -> Optional.of(Integer.parseInt(text))
                            .filter(number -> number >= lowest && number <= highest)
            );
        }

        /**
         * Only HTTPS, because the services tell the application which files to download and how to check them.
         */
        private URI address(String key) {
            return value(
                    key, "an address that starts with https://", text -> Optional.of(URI.create(text))
                            .filter(uri -> "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null)
            );
        }

        /**
         * An address that others are added to. Without the slash, its last part would be replaced.
         */
        private URI folder(String key) {
            URI address = address(key);
            return address.toString().endsWith("/") ? address : URI.create(address + "/");
        }

        /**
         * The value itself is not reported, because an address can contain a password and log files are shared.
         */
        private <T> T value(String key, String expected, Function<String, Optional<T>> parser) {
            String text = custom.getProperty(key);
            if (text != null) {
                try {
                    Optional<T> value = parser.apply(text.trim());
                    if (value.isPresent()) {
                        return value.get();
                    }
                } catch (IllegalArgumentException e) {
                    // Reported below, like a value that is out of range.
                }
                problems.add(file + ": " + key + " must be " + expected + ", so the default is used");
            }
            return parser.apply(DEFAULTS.getProperty(key)).orElseThrow(() -> new IllegalStateException(key));
        }
    }
}
