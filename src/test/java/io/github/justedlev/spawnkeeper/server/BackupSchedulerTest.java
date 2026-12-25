package io.github.justedlev.spawnkeeper.server;

import io.github.justedlev.spawnkeeper.Configuration;
import io.github.justedlev.spawnkeeper.UserException;
import io.github.justedlev.spawnkeeper.files.AppStorage;
import io.github.justedlev.spawnkeeper.files.Backups;
import io.github.justedlev.spawnkeeper.files.Eula;
import io.github.justedlev.spawnkeeper.model.BackupSchedule;
import io.github.justedlev.spawnkeeper.model.ServerProfile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

@Timeout(60)
class BackupSchedulerTest {

    private static final Duration RETRY_DELAY = Duration.ofHours(1);
    private static final BackupSchedule SCHEDULE = new BackupSchedule(6, 2);

    @TempDir
    Path home;
    @TempDir
    Path directory;

    private final TestClock clock = new TestClock();
    private BackupScheduler scheduler = new BackupScheduler(clock, RETRY_DELAY);
    private ServerManager manager;
    private Server server;

    /** Stands still until a test moves it, and can do something in the middle of a backup. */
    private static final class TestClock extends Clock {

        private Instant now = Instant.parse("2026-01-02T00:00:00Z");
        private Runnable duringBackup;
        private Server watched;

        @Override
        public Instant instant() {
            if (duringBackup != null && watched.isBusy()) {
                Runnable action = duringBackup;
                duringBackup = null;
                action.run();
            }
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            throw new UnsupportedOperationException();
        }

    }

    @BeforeEach
    void setUp() throws Exception {
        manager = new ServerManager(AppStorage.inHome(home), Configuration.defaults());
        Eula.setAccepted(directory, true);
        server = manager.add(ServerProfile.create("Test", FakeServer.createJar(directory)));
        clock.watched = server;
        Files.writeString(Files.createDirectories(directory.resolve("world")).resolve("level.dat"), "world");
        manager.updateBackups(server, SCHEDULE);
    }

    @AfterEach
    void tearDown() throws Exception {
        server.process().kill();
        awaitInactive();
    }

    private void awaitInactive() throws InterruptedException {
        while (server.process().state().isActive()) {
            Thread.sleep(20);
        }
    }

    private void start() throws Exception {
        server.start();
        while (server.process().state() != ServerState.RUNNING) {
            Thread.sleep(20);
        }
    }

    private void checkAfter(Duration time) throws InterruptedException {
        clock.now = clock.now.plus(time);
        scheduler.check(manager.servers());
    }

    private void check() throws InterruptedException {
        checkAfter(Duration.ZERO);
    }

    private List<String> backups() throws IOException {
        Path backups = directory.resolve(Backups.DIRECTORY);
        if (!Files.exists(backups)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(backups)) {
            return files.map(file -> file.getFileName().toString()).sorted().toList();
        }
    }

    private String failure() {
        AutomaticBackups.Result result = server.automaticBackups().result();
        return result == null || result.error() == null ? null : ((UserException) result.error()).key();
    }

    @Test
    void isOffByDefault() throws Exception {
        manager.updateBackups(server, BackupSchedule.OFF);
        start();
        check();
        assertEquals(List.of(), backups());
        assertFalse(new Server(server.profile(), Configuration.defaults()).automaticBackups().schedule().enabled());
    }

    @Test
    void backsUpAtTheIntervalAndKeepsTheNewest() throws Exception {
        start();
        check();
        assertEquals(List.of("auto-2026-01-02_00-00-00.zip"), backups());
        checkAfter(Duration.ofHours(6).minusSeconds(1));
        assertEquals(1, backups().size());
        checkAfter(Duration.ofSeconds(1));
        assertEquals(List.of("auto-2026-01-02_00-00-00.zip", "auto-2026-01-02_06-00-00.zip"), backups());
        checkAfter(Duration.ofHours(6));
        assertEquals(List.of("auto-2026-01-02_06-00-00.zip", "auto-2026-01-02_12-00-00.zip"), backups());
        assertFalse(server.automaticBackups().hasProblem());
        assertTrue(server.process().log().readSince(0).lines().contains("> save-on"));
    }

    @Test
    void skipsStoppedServerAndCatchesUpOnce() throws Exception {
        check();
        assertEquals(List.of(), backups());
        start();
        check();
        server.process().stop();
        awaitInactive();
        checkAfter(Duration.ofDays(3));
        assertEquals(1, backups().size());

        start();
        check();
        assertEquals(List.of("auto-2026-01-02_00-00-00.zip", "auto-2026-01-05_00-00-00.zip"), backups());
        checkAfter(Duration.ofHours(5));
        assertEquals(2, backups().size());
        assertNull(failure());
    }

    @Test
    void remembersTheLastBackupAfterTheApplicationWasClosed() throws Exception {
        start();
        check();
        scheduler = new BackupScheduler(clock, RETRY_DELAY);
        checkAfter(Duration.ofHours(5));
        assertEquals(1, backups().size());

        scheduler = new BackupScheduler(clock, RETRY_DELAY);
        checkAfter(Duration.ofDays(2));
        check();
        assertEquals(2, backups().size());
    }

    @Test
    void skipsServerThatIsStartingStoppingOrBusy() throws Exception {
        // The state cannot change while this thread holds the lock of the process.
        synchronized (server.process()) {
            server.start();
            assertEquals(ServerState.STARTING, server.process().state());
            check();
        }
        while (server.process().state() != ServerState.RUNNING) {
            Thread.sleep(20);
        }
        server.process().reserve(false);
        check();
        assertTrue(server.isBusy());
        server.process().release();
        synchronized (server.process()) {
            server.process().stop();
            assertEquals(ServerState.STOPPING, server.process().state());
            check();
        }
        assertEquals(List.of(), backups());
        assertNull(server.automaticBackups().result());
    }

    @Test
    void stoppingDuringTheBackupIsNotAFailure() throws Exception {
        start();
        clock.duringBackup = () -> {
            assertTrue(server.automaticBackups().isWorking());
            // Closing the window waits for this, as it does for a manual backup.
            assertTrue(manager.hasUnfinishedWork());
            server.process().stop();
        };
        check();
        assertEquals(List.of(), backups());
        assertNull(server.automaticBackups().result());
        assertFalse(server.isBusy());
        assertFalse(server.automaticBackups().isWorking());

        awaitInactive();
        start();
        check();
        assertEquals(1, backups().size());
    }

    @Test
    void closingTheWindowWaitsForTheBackup() throws Exception {
        start();
        clock.duringBackup = manager::stopIdle;
        check();
        assertEquals(1, backups().size());
        assertEquals(ServerState.RUNNING, server.process().state());
        manager.stopIdle();
        assertEquals(ServerState.STOPPING, server.process().state());
    }

    @Test
    void failureKeepsOldBackupsAndIsRetriedLater() throws Exception {
        start();
        check();
        checkAfter(Duration.ofHours(6));
        List<String> before = backups();
        Path world = Files.move(directory.resolve("world"), directory.resolve("elsewhere"));

        checkAfter(Duration.ofHours(6));
        AutomaticBackups.Result failed = server.automaticBackups().result();
        assertEquals("error.backup.no-world", failure());
        assertTrue(server.automaticBackups().hasProblem());
        assertEquals(before, backups());
        assertFalse(server.isBusy());

        // The same result means that there was no new attempt.
        checkAfter(RETRY_DELAY.minusSeconds(1));
        assertSame(failed, server.automaticBackups().result());
        Files.move(world, directory.resolve("world"));
        checkAfter(Duration.ofSeconds(1));
        assertFalse(server.automaticBackups().hasProblem());
        assertEquals(List.of("auto-2026-01-02_06-00-00.zip", "auto-2026-01-02_13-00-00.zip"), backups());
    }

    @Test
    void oneFailureDoesNotStopTheOtherServers(@TempDir Path other) throws Exception {
        // The first server in the list has no world.
        Files.delete(directory.resolve("world/level.dat"));
        Eula.setAccepted(other, true);
        Server second = manager.add(ServerProfile.create("Second", FakeServer.createJar(other)));
        Files.writeString(Files.createDirectories(other.resolve("world")).resolve("level.dat"), "world");
        manager.updateBackups(second, SCHEDULE);
        start();
        second.start();
        try {
            while (second.process().state() != ServerState.RUNNING) {
                Thread.sleep(20);
            }
            check();
            assertEquals("error.backup.no-world", failure());
            assertNotNull(second.automaticBackups().result().created());
        } finally {
            second.process().kill();
            while (second.process().state().isActive()) {
                Thread.sleep(20);
            }
        }
    }

    @Test
    void neverDeletesOtherBackups() throws Exception {
        Path manual = WorldBackup.create(server);
        WorldBackup.restore(server, manual);
        Path backups = directory.resolve(Backups.DIRECTORY);
        Files.writeString(backups.resolve("auto-2020-01-01_00-00-00 before the update.zip"), "renamed");
        List<String> others = backups();
        assertEquals(3, others.size());

        manager.updateBackups(server, new BackupSchedule(1, 1));
        start();
        for (int i = 0; i < 3; i++) {
            checkAfter(Duration.ofHours(1));
        }
        assertTrue(backups().containsAll(others));
        assertEquals(4, backups().size());
        assertTrue(backups().contains("auto-2026-01-02_03-00-00.zip"));
    }

    @Test
    void usesTheScheduleAtTheEndOfTheBackup() throws Exception {
        manager.updateBackups(server, new BackupSchedule(6, 1));
        start();
        check();
        clock.duringBackup = () -> assertDoesNotThrow(() -> manager.updateBackups(server, SCHEDULE));
        checkAfter(Duration.ofHours(6));
        assertEquals(2, backups().size());
    }

    @Test
    void clockThatWasSetBackDoesNotStopTheSchedule() throws Exception {
        start();
        check();
        checkAfter(Duration.ofDays(-365));
        assertEquals(1, backups().size());
        checkAfter(Duration.ofHours(6));
        // The new backup stays, although the other one seems to be newer.
        assertTrue(backups().contains("auto-2025-01-02_06-00-00.zip"));
        checkAfter(Duration.ofHours(1));
        assertEquals(2, backups().size());
    }

    @Test
    void savesTheScheduleNextToTheServers() throws Exception {
        assertEquals(SCHEDULE, new ServerManager(AppStorage.inHome(home), Configuration.defaults()).servers().get(0)
                .automaticBackups().schedule());

        // Data from a version without automatic backups.
        Files.delete(home.resolve(".spawnkeeper/backups.json"));
        Server loaded = new ServerManager(AppStorage.inHome(home), Configuration.defaults()).servers().get(0);
        assertEquals(server.profile(), loaded.profile());
        assertEquals(BackupSchedule.OFF, loaded.automaticBackups().schedule());

        Files.writeString(home.resolve(".spawnkeeper/backups.json"),
                "{\"" + server.profile().id() + "\": {\"intervalHours\": 5}, \"removed\": {\"new\": true}}");
        assertEquals(new BackupSchedule(5, 10), new ServerManager(AppStorage.inHome(home), Configuration.defaults())
                .servers().get(0)
                .automaticBackups().schedule());

        // Starting with empty settings would overwrite the saved ones.
        Files.writeString(home.resolve(".spawnkeeper/backups.json"), "{");
        assertThrows(IOException.class, () -> new ServerManager(AppStorage.inHome(home), Configuration.defaults()));
    }

}
