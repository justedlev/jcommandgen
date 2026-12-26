package io.github.justedlev.spawnkeeper.mods.catalog;

import io.github.justedlev.spawnkeeper.UserException;
import io.github.justedlev.spawnkeeper.mods.local.Loader;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;

import java.nio.channels.ClosedByInterruptException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModCatalogTest {

    private static final ModTarget TARGET = new ModTarget(Loader.FABRIC, "1.21.1");
    private static final Duration SHORT = Duration.ofMillis(500);

    @TempDir
    Path directory;

    private FakeModrinth modrinth;

    @BeforeEach
    void setUp() throws Exception {
        modrinth = new FakeModrinth();
        modrinth.version("a1", "A");
    }

    @AfterEach
    void tearDown() {
        modrinth.close();
    }

    @Test
    void stopsStalledDownload() throws Exception {
        ModCatalog catalog = modrinth.catalog(SHORT);
        ModVersion.File file = catalog.versions("A", TARGET).get(0).file();
        modrinth.stalled = "/files/";
        Path target = directory.resolve("0.jar");
        assertStalls(() -> catalog.download(
                file, target, count -> {
                }
        ));
        assertFalse(Files.exists(target));
    }

    @Test
    void stopsStalledAnswer() {
        ModCatalog catalog = modrinth.catalog(SHORT);
        modrinth.stalled = "/v2/";
        assertStalls(() -> catalog.search(TARGET, ""));
    }

    private static void assertStalls(Executable action) {
        assertTimeoutPreemptively(
                Duration.ofSeconds(30), () -> assertEquals(
                        "error.download.timeout",
                        assertThrows(UserException.class, action).key()
                )
        );
    }

    @Test
    void rejectsLongerFileThanAnnounced() throws Exception {
        modrinth.version("b1", "B").file("size", 3);
        ModCatalog catalog = modrinth.catalog();
        ModVersion.File file = catalog.versions("B", TARGET).get(0).file();
        Path target = directory.resolve("0.jar");
        assertEquals(
                "error.download.checksum", assertThrows(
                        UserException.class,
                        () -> catalog.download(
                                file, target, count -> {
                                }
                        )
                ).key()
        );
        assertFalse(Files.exists(target));
    }

    @Test
    void cancelsStalledDownload() throws Exception {
        ModCatalog catalog = modrinth.catalog();
        ModVersion.File file = catalog.versions("A", TARGET).get(0).file();
        modrinth.stalled = "/files/";
        Path target = directory.resolve("0.jar");
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch stopped = new CountDownLatch(1);
        AtomicReference<Exception> error = new AtomicReference<>();
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            // The interface cancels its work in the same way.
            Future<?> work = executor.submit(() -> {
                try {
                    catalog.download(file, target, count -> started.countDown());
                } catch (Exception e) {
                    error.set(e);
                } finally {
                    stopped.countDown();
                }
            });
            assertTrue(started.await(10, TimeUnit.SECONDS));
            work.cancel(true);
            assertTrue(stopped.await(10, TimeUnit.SECONDS));
        } finally {
            executor.shutdownNow();
        }
        // An interrupt can also arrive while the received data is written.
        assertTrue(
                error.get() instanceof InterruptedException
                        || error.get() instanceof ClosedByInterruptException, () -> "Unexpected: " + error.get()
        );
        assertFalse(Files.exists(target));
    }
}
