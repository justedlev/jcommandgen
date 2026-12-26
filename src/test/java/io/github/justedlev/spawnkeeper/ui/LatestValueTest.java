package io.github.justedlev.spawnkeeper.ui;

import io.github.justedlev.spawnkeeper.Configuration;
import io.github.justedlev.spawnkeeper.files.AppStorage;
import io.github.justedlev.spawnkeeper.model.ServerProfile;
import io.github.justedlev.spawnkeeper.server.Server;
import io.github.justedlev.spawnkeeper.server.ServerManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

@Timeout(60)
class LatestValueTest {

    private static final Duration LONG = Duration.ofHours(1);

    @TempDir
    Path directory;

    /**
     * Stands in for the JavaFX thread, which the tests do not start.
     */
    private final BlockingQueue<Runnable> interfaceThread = new LinkedBlockingQueue<>();
    private final Background background = new Background(interfaceThread::add);
    private final AtomicInteger readings = new AtomicInteger();
    private Server first;
    private Server second;

    @BeforeEach
    void createServers() throws Exception {
        ServerManager manager = new ServerManager(AppStorage.inHome(directory), Configuration.defaults());
        first = manager.add(ServerProfile.create("First", createJar("first")));
        second = manager.add(ServerProfile.create("Second", createJar("second")));
    }

    private Path createJar(String name) throws IOException {
        return Files.createFile(Files.createDirectory(directory.resolve(name)).resolve("server.jar"));
    }

    @Test
    void readsAgainOnlyAfterPause() throws Exception {
        LatestValue<Integer> value = counting(LONG);
        value.refresh(first, true);
        value.refresh(first, true);
        assertEquals(Optional.empty(), value.get());
        report();
        assertEquals(Optional.of(1), value.get());
        value.refresh(first, true);
        assertEquals(1, readings.get());

        LatestValue<Integer> eager = counting(Duration.ZERO);
        eager.refresh(first, true);
        report();
        eager.refresh(first, true);
        report();
        assertEquals(Optional.of(3), eager.get());
    }

    @Test
    void keepsValueWhileReadingIsNotAllowed() throws Exception {
        LatestValue<Integer> value = counting(LONG);
        value.refresh(first, false);
        assertEquals(0, readings.get());
        value.refresh(first, true);
        report();
        value.refresh(first, false);
        assertEquals(Optional.of(1), value.get());
        // What was not allowed has probably changed something.
        value.refresh(first, true);
        report();
        assertEquals(Optional.of(2), value.get());
    }

    @Test
    void stopsReadingOfPreviousServer() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch interrupted = new CountDownLatch(1);
        LatestValue<String> value = new LatestValue<>(
                background, LONG, server -> {
            if (server == second) {
                return "second";
            }
            started.countDown();
            try {
                new CountDownLatch(1).await();
            } catch (InterruptedException e) {
                interrupted.countDown();
            }
            return "first";
        }
        );
        value.refresh(first, true);
        started.await();
        value.refresh(second, true);
        interrupted.await();
        // In any order, and the first one is ignored.
        report();
        report();
        assertEquals(Optional.of("second"), value.get());

        value.refresh(null, true);
        assertEquals(Optional.empty(), value.get());
    }

    @Test
    void forgetsValueAfterFailure() throws Exception {
        LatestValue<Integer> value = new LatestValue<>(
                background, Duration.ZERO, server -> {
            if (readings.incrementAndGet() == 2) {
                throw new IOException();
            }
            return readings.get();
        }
        );
        for (Optional<Integer> expected : List.of(Optional.of(1), Optional.<Integer>empty(), Optional.of(3))) {
            value.refresh(first, true);
            report();
            assertEquals(expected, value.get());
        }
    }

    private LatestValue<Integer> counting(Duration pause) {
        return new LatestValue<>(background, pause, server -> readings.incrementAndGet());
    }

    private void report() throws InterruptedException {
        Runnable report = interfaceThread.poll(10, TimeUnit.SECONDS);
        assertNotNull(report, "Nothing was reported");
        report.run();
    }
}
