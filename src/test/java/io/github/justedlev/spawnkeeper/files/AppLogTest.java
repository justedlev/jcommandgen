package io.github.justedlev.spawnkeeper.files;

import io.github.justedlev.spawnkeeper.Configuration;
import io.github.justedlev.spawnkeeper.UserException;
import io.github.justedlev.spawnkeeper.ui.Texts;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Logger;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

class AppLogTest {

    private final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();

    @TempDir
    Path directory;

    /** Windows cannot delete the temporary directory while the file is open. */
    @AfterEach
    void stop() {
        Logger logger = Logger.getLogger("spawnkeeper");
        for (Handler handler : logger.getHandlers()) {
            logger.removeHandler(handler);
            handler.close();
        }
        Thread.setDefaultUncaughtExceptionHandler(previous);
    }

    @Test
    void logsShownErrorsWithStackTrace() throws IOException {
        Path data = directory.resolve("100% new/data");
        AppLog.start(data, Configuration.defaults());
        new Texts("en").describe(new IOException("Диск", new IllegalStateException("cause")));
        String log = Files.readString(data.resolve("spawnkeeper.0.log"));
        assertTrue(log.contains("SEVERE Unexpected error"), log);
        assertTrue(log.contains("java.io.IOException: Диск"), log);
        assertTrue(log.contains("at " + AppLogTest.class.getName() + ".logsShownErrorsWithStackTrace"), log);
        assertTrue(log.contains("Caused by: java.lang.IllegalStateException: cause"), log);
        assertTrue(log.contains("Java " + System.getProperty("java.version")), log);
    }

    @Test
    void logsUserProblemsWithoutDetails() throws IOException {
        AppLog.start(directory, Configuration.defaults());
        new Texts("en").describe(new UserException("error.java.missing", "/home/player/java"));
        String log = log();
        assertTrue(log.contains("INFO error.java.missing"), log);
        assertFalse(log.contains("/home/player/java"), log);
        assertFalse(log.contains("\tat "), log);
    }

    @Test
    void logsUncaughtExceptions() throws Exception {
        AppLog.start(directory, Configuration.defaults());
        Thread thread = new Thread(() -> {
            throw new StackOverflowError("test");
        }, "worker");
        thread.start();
        thread.join();
        String log = log();
        assertTrue(log.contains("SEVERE Uncaught exception in thread worker"), log);
        assertTrue(log.contains("java.lang.StackOverflowError: test"), log);
    }

    @Test
    void limitsSize() throws IOException {
        int limit = 20_000;
        AppLog.start(directory, limit, 2);
        for (int i = 0; i < 200; i++) {
            AppLog.error(new IOException("error " + i));
        }
        assertTrue(log().contains("error 199"));
        List<Path> files;
        try (Stream<Path> list = Files.list(directory)) {
            files = list.filter(file -> file.toString().endsWith(".log")).toList();
        }
        assertEquals(2, files.size());
        for (Path file : files) {
            // A file is replaced after the message that exceeds the limit.
            assertTrue(Files.size(file) < 2 * limit, file + ": " + Files.size(file));
        }
    }

    @Test
    void keepsMessagesOfPreviousStart() throws IOException {
        AppLog.start(directory, Configuration.defaults());
        AppLog.error(new IOException("first"));
        stop();
        AppLog.start(directory, Configuration.defaults());
        AppLog.error(new IOException("second"));
        assertTrue(log().contains("first"));
        assertTrue(log().contains("second"));
    }

    @Test
    void worksWithoutFile() throws IOException {
        Path file = Files.createFile(directory.resolve("file"));
        assertDoesNotThrow(() -> AppLog.start(file, Configuration.defaults()));
        assertDoesNotThrow(() -> AppLog.error(new IOException("test")));
    }

    @Test
    void portableVersionLogsToItsFolder() {
        assertEquals(directory.resolve(".spawnkeeper"), AppStorage.inHome(directory).logDirectory());
        assertEquals(directory.toAbsolutePath().resolve("data"), AppStorage.portable(directory).logDirectory());
    }

    private String log() throws IOException {
        return Files.readString(directory.resolve("spawnkeeper.0.log"));
    }

}
