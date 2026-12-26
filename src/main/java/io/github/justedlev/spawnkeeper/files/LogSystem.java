package io.github.justedlev.spawnkeeper.files;

import io.github.justedlev.spawnkeeper.Configuration;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.logging.log4j.core.config.Configurator;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Starts the log, as Spring Boot does: the settings become system properties, which {@code log4j2-spawnkeeper.xml}
 * reads.
 */
@Slf4j
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class LogSystem {

    /**
     * Not {@code log4j2.xml}, because Log4j would load that before the settings are known.
     */
    private static final String CONFIGURATION = "/log4j2-spawnkeeper.xml";
    private static final String PREFIX = "spawnkeeper.logging.";
    /**
     * The highest number that {@code logging.files} allows.
     */
    private static final int MAX_FILES = 20;

    /**
     * Starts to write to files in the given directory and to log uncaught exceptions.
     */
    public static void start(Path directory, Configuration configuration) {
        start(directory, configuration, configuration.logFileSize());
    }

    static void start(Path directory, Configuration configuration, int maxFileSize) {
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> LOG.error("Uncaught exception", error));
        set("level", configuration.logLevel());
        set("directory", directory);
        // A percent sign has a special meaning in the names of older files.
        set("older-directory", directory.toString().replace("%", "%%"));
        set("file-size", maxFileSize);
        // Log4j always keeps one older file, so a single file needs the list below.
        set("highest-index", Math.max(1, configuration.logFiles() - 1));
        set(
                "unwanted-indexes",
                IntStream.rangeClosed(configuration.logFiles(), MAX_FILES)
                        .mapToObj(String::valueOf)
                        .collect(Collectors.joining("|"))
        );
        IOException problem = null;
        try {
            Files.createDirectories(directory);
        } catch (IOException e) {
            problem = e;
        }
        Configurator.reconfigure(configurationFile());
        if (problem != null) {
            // The application works without the file, and the messages still go to the standard error stream.
            LOG.warn("The log file cannot be written", problem);
        }
    }

    private static void set(String name, Object value) {
        System.setProperty(PREFIX + name, value.toString());
    }

    private static URI configurationFile() {
        try {
            return LogSystem.class.getResource(CONFIGURATION).toURI();
        } catch (URISyntaxException e) {
            throw new IllegalStateException(e);
        }
    }
}
