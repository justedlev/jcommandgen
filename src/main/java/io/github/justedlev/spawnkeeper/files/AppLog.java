package io.github.justedlev.spawnkeeper.files;

import io.github.justedlev.spawnkeeper.Configuration;
import io.github.justedlev.spawnkeeper.UserException;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.logging.FileHandler;
import java.util.logging.Formatter;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

/**
 * Writes the errors of the application to a file that users can add to a problem report.
 *
 * <p>Never pass passwords, console commands, or server output to it, because such reports are public.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class AppLog {

    /** The newest messages are in the file with the number 0. */
    private static final String FILE = "spawnkeeper.%g.log";
    /** Not the root logger, so that messages of the libraries stay out of the file. */
    private static final Logger LOGGER = Logger.getLogger("spawnkeeper");

    /** Starts to write to files in the given directory and to log uncaught exceptions. */
    public static void start(Path directory, Configuration configuration) {
        start(directory, configuration.logFileSize(), configuration.logFiles());
    }

    static void start(Path directory, int maxFileSize, int files) {
        Thread.setDefaultUncaughtExceptionHandler((thread, error) ->
                LOGGER.log(Level.SEVERE, "Uncaught exception in thread " + thread.getName(), error));
        try {
            Files.createDirectories(directory);
            // A percent sign has a special meaning in the pattern.
            String pattern = directory.toString().replace("%", "%%") + "/" + FILE;
            FileHandler handler = new FileHandler(pattern, maxFileSize, files, true);
            handler.setEncoding(StandardCharsets.UTF_8.name());
            handler.setFormatter(new LineFormatter());
            LOGGER.addHandler(handler);
        } catch (IOException | RuntimeException e) {
            // The application works without the file, and the messages still go to the standard error stream.
            LOGGER.log(Level.WARNING, "The log file cannot be written", e);
        }
        // Only the packaged jar file knows its version.
        String version = AppLog.class.getPackage().getImplementationVersion();
        LOGGER.info("Spawnkeeper " + (version == null ? "(development version)" : version)
                + ", Java " + System.getProperty("java.version")
                + ", " + System.getProperty("os.name") + " " + System.getProperty("os.version"));
    }

    /** Logs an error with its stack trace, or only the text key if it is a problem that the user can solve. */
    public static void error(Throwable error) {
        if (error instanceof UserException user) {
            LOGGER.info(user.key());
        } else {
            LOGGER.log(Level.SEVERE, "Unexpected error", error);
        }
    }

    public static void warn(String message) {
        LOGGER.warning(message);
    }

    private static final class LineFormatter extends Formatter {

        private static final DateTimeFormatter TIME =
                DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());

        @Override
        public String format(LogRecord entry) {
            StringWriter text = new StringWriter();
            PrintWriter writer = new PrintWriter(text);
            writer.println(TIME.format(entry.getInstant()) + " " + entry.getLevel().getName()
                    + " " + entry.getMessage());
            if (entry.getThrown() != null) {
                entry.getThrown().printStackTrace(writer);
            }
            return text.toString();
        }

    }

}
