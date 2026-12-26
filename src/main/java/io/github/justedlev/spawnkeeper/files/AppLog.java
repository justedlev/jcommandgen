package io.github.justedlev.spawnkeeper.files;

import io.github.justedlev.spawnkeeper.Configuration;
import io.github.justedlev.spawnkeeper.UserException;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.FileHandler;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Writes what the application does, and its errors, to a file that users can add to a problem report. Each class has a
 * log of its own, whose name is in every line.
 *
 * <p>Such reports are public. Never pass passwords, console commands, server output, player names, network addresses,
 * names of servers, or paths to it. Errors can be passed, because {@link LogFormatter} leaves their messages out.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class AppLog {

    /**
     * The newest messages are in the file with the number 0.
     */
    private static final String FILE = "spawnkeeper.%g.log";
    /**
     * Above the logs of all classes. Not the root logger, so that messages of the libraries stay out of the file.
     */
    static final Logger ALL = Logger.getLogger(Configuration.class.getPackageName());

    private final Logger logger;

    public static AppLog of(Class<?> type) {
        return new AppLog(Logger.getLogger(type.getName()));
    }

    /**
     * Starts to write to files in the given directory and to log uncaught exceptions.
     */
    public static void start(Path directory, Configuration configuration) {
        start(directory, configuration, configuration.logFileSize());
    }

    static void start(Path directory, Configuration configuration, int maxFileSize) {
        AppLog log = of(AppLog.class);
        Thread.setDefaultUncaughtExceptionHandler((thread, error) ->
                log.write(Level.SEVERE, "Uncaught exception", error));
        ALL.setLevel(configuration.logLevel().level());
        try {
            Files.createDirectories(directory);
            // A percent sign has a special meaning in the pattern.
            String pattern = directory.toString().replace("%", "%%") + "/" + FILE;
            FileHandler handler = new FileHandler(pattern, maxFileSize, configuration.logFiles(), true);
            handler.setEncoding(StandardCharsets.UTF_8.name());
            handler.setFormatter(new LogFormatter());
            ALL.addHandler(handler);
        } catch (IOException | RuntimeException e) {
            // The application works without the file, and the messages still go to the standard error stream.
            log.warn("The log file cannot be written", e);
        }
    }

    /**
     * Logs an error with its stack trace, or only the text key if it is a problem that the user can solve.
     */
    public void error(Throwable error) {
        if (error instanceof UserException user) {
            // Without a stack trace, the class that found the problem says more than the one that shows it.
            StackTraceElement[] trace = user.getStackTrace();
            AppLog origin = trace.length == 0 ? this : new AppLog(Logger.getLogger(trace[0].getClassName()));
            origin.info(user.key());
        } else {
            write(Level.SEVERE, "Unexpected error", error);
        }
    }

    public void warn(String message) {
        write(Level.WARNING, message, null);
    }

    /**
     * Logs a failure that is not logged elsewhere, with its stack trace unless the user can solve the problem.
     */
    public void warn(String message, Throwable error) {
        if (error instanceof UserException) {
            warn(message + ": " + reason(error));
        } else {
            write(Level.WARNING, message, error);
        }
    }

    public void info(String message) {
        write(Level.INFO, message, null);
    }

    public void debug(String message) {
        write(Level.FINE, message, null);
    }

    /**
     * Names an error in one line, without private data.
     */
    public static String reason(Throwable error) {
        return error instanceof UserException user ? user.key() : LogFormatter.describe(error);
    }

    private void write(Level level, String message, Throwable error) {
        try {
            logger.logp(level, logger.getName(), null, message, error);
        } catch (RuntimeException e) {
            // Nothing that is logged may fail because of the log.
        }
    }
}
