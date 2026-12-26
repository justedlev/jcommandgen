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
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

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

    /**
     * Stands still until a test moves it, and can do something in the middle of a backup.
     */
    private static final class TestClock extends Clock {

        private Instant now = Instant.parse("2026-01-02T00:00:00Z");
        private Runnable duringBackup;
        private Server watched;
        private ZoneId zone = ZoneOffset.UTC;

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
            return zone;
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

    /**
     * Reads everything from the saved files, as after a restart of the application. The server is stopped.
     */
    private void reopen() throws Exception {
        server.process().kill();
        awaitInactive();
        manager = new ServerManager(AppStorage.inHome(home), Configuration.defaults());
        server = manager.servers().getFirst();
        clock.watched = server;
        scheduler = new BackupScheduler(clock, RETRY_DELAY);
    }

    private void checkAt(String localTime) throws InterruptedException {
        clock.now = at(localTime);
        check();
    }

    private Instant at(String localTime) {
        return LocalDateTime.parse(localTime).atZone(clock.zone).toInstant();
    }

    private void daily(String time) throws IOException {
        manager.updateBackups(server, BackupSchedule.daily(LocalTime.parse(time), 10, clock.now));
    }

    private Instant next() {
        return server.automaticBackups().next(clock).orElseThrow();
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
    void skipsFoliaWithoutErrorAndWorksAgainWithAnotherServer() throws Exception {
        FakeServer.createFoliaJar(directory);
        // An error of the server that was in the folder before.
        server.automaticBackups().setResult(
                new AutomaticBackups.Result(clock.now, null, new UserException("error.backup.save")));
        assertTrue(server.automaticBackups().hasProblem());
        start();
        for (int i = 0; i < 3; i++) {
            checkAfter(Duration.ofHours(6));
            assertNull(server.automaticBackups().result());
        }
        assertEquals(List.of(), backups());
        assertEquals(SCHEDULE, server.automaticBackups().schedule());
        assertFalse(server.process().log().readSince(0).lines().stream().anyMatch(line -> line.startsWith("> ")));

        server.process().stop();
        awaitInactive();
        FakeServer.createJar(directory);
        start();
        check();
        assertEquals(1, backups().size());
        assertNull(failure());
    }

    @Test
    void remembersTheLastBackupAfterTheApplicationWasClosed() throws Exception {
        start();
        check();
        reopen();
        start();
        checkAfter(Duration.ofHours(5));
        assertEquals(1, backups().size());

        reopen();
        start();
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
        assertEquals(
                SCHEDULE, new ServerManager(AppStorage.inHome(home), Configuration.defaults()).servers().get(0)
                        .automaticBackups().schedule()
        );

        // Data from a version without automatic backups.
        Files.delete(home.resolve(".spawnkeeper/backups.json"));
        Server loaded = new ServerManager(AppStorage.inHome(home), Configuration.defaults()).servers().get(0);
        assertEquals(server.profile(), loaded.profile());
        assertEquals(BackupSchedule.OFF, loaded.automaticBackups().schedule());

        Files.writeString(
                home.resolve(".spawnkeeper/backups.json"),
                "{\"" + server.profile().id() + "\": {\"intervalHours\": 5}, \"removed\": {\"new\": true}}"
        );
        assertEquals(
                new BackupSchedule(5, 10), new ServerManager(AppStorage.inHome(home), Configuration.defaults())
                        .servers().get(0)
                        .automaticBackups().schedule()
        );

        // Starting with empty settings would overwrite the saved ones.
        Files.writeString(home.resolve(".spawnkeeper/backups.json"), "{");
        assertThrows(IOException.class, () -> new ServerManager(AppStorage.inHome(home), Configuration.defaults()));
    }

    @Test
    void backsUpEveryDayAtTheSetTime() throws Exception {
        clock.now = at("2026-01-02T15:00");
        daily("04:00");
        start();
        check();
        // The time had passed before it was chosen, so nothing was missed.
        assertEquals(List.of(), backups());
        assertEquals(at("2026-01-03T04:00"), next());

        checkAt("2026-01-03T03:59:59");
        assertEquals(List.of(), backups());
        checkAt("2026-01-03T04:00:05");
        assertEquals(List.of("auto-2026-01-03_04-00-05.zip"), backups());
        assertEquals(at("2026-01-04T04:00"), next());
        checkAt("2026-01-03T23:00");
        assertEquals(1, backups().size());
        checkAt("2026-01-04T04:00");
        checkAt("2026-01-04T04:00:10");
        assertEquals(List.of("auto-2026-01-03_04-00-05.zip", "auto-2026-01-04_04-00-00.zip"), backups());
    }

    @Test
    void backsUpOnTheChosenDays() throws Exception {
        // A Friday.
        clock.now = at("2026-01-02T04:00");
        manager.updateBackups(
                server, BackupSchedule.weekly(
                        Set.of(DayOfWeek.MONDAY, DayOfWeek.FRIDAY),
                        LocalTime.of(4, 0), 10, clock.now
                )
        );
        start();
        for (int hour = 0; hour < 14 * 24; hour++) {
            checkAfter(Duration.ofHours(1));
        }
        assertEquals(
                List.of(
                        "auto-2026-01-05_04-00-00.zip", "auto-2026-01-09_04-00-00.zip",
                        "auto-2026-01-12_04-00-00.zip", "auto-2026-01-16_04-00-00.zip"
                ), backups()
        );
        assertEquals(at("2026-01-19T04:00"), next());
    }

    @Test
    void catchesUpOnceAfterMissedSetTimes() throws Exception {
        clock.now = at("2026-01-02T15:00");
        daily("04:00");
        checkAt("2026-01-05T12:00");
        assertEquals(List.of(), backups());
        assertFalse(next().isAfter(clock.now));

        // The choice is saved, so also a first backup that was missed while the application was closed is made.
        reopen();
        assertTrue(server.automaticBackups().next(clock).isEmpty());
        start();
        check();
        checkAt("2026-01-05T18:00");
        assertEquals(List.of("auto-2026-01-05_12-00-00.zip"), backups());
        assertEquals(at("2026-01-06T04:00"), next());

        reopen();
        check();
        assertEquals(at("2026-01-06T04:00"), next());
        start();
        checkAt("2026-01-06T03:00");
        assertEquals(1, backups().size());
        checkAt("2026-01-06T05:00");
        assertEquals(2, backups().size());
    }

    @Test
    void changingTheTimeDoesNotStartBackup() throws Exception {
        start();
        check();
        checkAt("2026-01-02T15:00");
        assertEquals(2, backups().size());
        checkAt("2026-01-02T16:00");
        daily("15:30");
        check();
        assertEquals(2, backups().size());
        assertEquals(at("2026-01-03T15:30"), next());
        manager.updateBackups(server, server.automaticBackups().schedule().withKeep(20));
        assertEquals(at("2026-01-03T15:30"), next());
    }

    @Test
    void failureAtTheSetTimeIsRetriedLater() throws Exception {
        daily("04:00");
        start();
        Path world = Files.move(directory.resolve("world"), directory.resolve("elsewhere"));
        checkAt("2026-01-02T04:00");
        assertEquals("error.backup.no-world", failure());
        assertEquals(at("2026-01-02T05:00"), next());
        Files.move(world, directory.resolve("world"));
        checkAt("2026-01-02T04:59");
        assertEquals(List.of(), backups());
        checkAt("2026-01-02T05:00");
        assertEquals(1, backups().size());
        assertEquals(at("2026-01-03T04:00"), next());
    }

    @Test
    void clockThatWasSetBackDoesNotStopSetTimes() throws Exception {
        daily("04:00");
        start();
        checkAt("2026-01-02T04:00:02");
        // A small correction must not repeat the backup.
        checkAt("2026-01-02T03:59:58");
        checkAt("2026-01-02T04:00:08");
        assertEquals(1, backups().size());
        assertEquals(at("2026-01-03T04:00"), next());

        checkAt("2025-01-02T12:00");
        assertEquals(1, backups().size());
        assertEquals(at("2025-01-03T04:00"), next());
        checkAt("2025-01-03T04:00");
        assertEquals(2, backups().size());

        // The time of the choice and the names of the backups are in the future now.
        reopen();
        start();
        checkAt("2024-01-02T12:00");
        assertEquals(3, backups().size());
        assertEquals(at("2024-01-03T04:00"), next());
    }

    /**
     * On 2026-03-29, the clocks in Berlin go from 02:00 to 03:00.
     */
    @Test
    void backsUpOnceWhenTheSetTimeIsSkipped() throws Exception {
        clock.zone = ZoneId.of("Europe/Berlin");
        clock.now = at("2026-03-28T12:00");
        daily("02:30");
        start();
        clock.now = Instant.parse("2026-03-29T00:00:00Z");
        for (int i = 0; i < 48 * 4; i++) {
            checkAfter(Duration.ofMinutes(15));
        }
        assertEquals(List.of("auto-2026-03-29_03-30-00.zip", "auto-2026-03-30_02-30-00.zip"), backups());
        assertEquals(at("2026-03-31T02:30"), next());
    }

    /**
     * On 2026-10-25, the clocks in Berlin go from 03:00 back to 02:00.
     */
    @Test
    void backsUpOnceWhenTheSetTimeComesTwice() throws Exception {
        clock.zone = ZoneId.of("Europe/Berlin");
        clock.now = at("2026-10-24T12:00");
        daily("02:30");
        start();
        clock.now = Instant.parse("2026-10-25T00:00:00Z");
        for (int i = 0; i < 48 * 4; i++) {
            checkAfter(Duration.ofMinutes(15));
            if (i == 2) {
                assertEquals(1, backups().size());
                // The name of the backup does not say which of the two times it was.
                reopen();
                start();
            }
        }
        assertEquals(List.of("auto-2026-10-25_02-30-00.zip", "auto-2026-10-26_02-30-00.zip"), backups());
        assertEquals(at("2026-10-27T02:30"), next());
    }

    @Test
    void knowsTheNextBackupOfStoppedServer() throws Exception {
        assertTrue(server.automaticBackups().next(clock).isEmpty());
        check();
        assertEquals(clock.now, next());
        start();
        check();
        server.process().stop();
        awaitInactive();
        assertEquals(clock.now.plus(Duration.ofHours(6)), next());
        manager.updateBackups(server, BackupSchedule.OFF);
        assertTrue(server.automaticBackups().next(clock).isEmpty());
    }

    @Test
    void savesSetTimes() throws Exception {
        Set<DayOfWeek> days = Set.of(DayOfWeek.SUNDAY, DayOfWeek.MONDAY);
        for (BackupSchedule schedule : List.of(
                BackupSchedule.daily(LocalTime.of(4, 0), 3, clock.now),
                BackupSchedule.weekly(days, LocalTime.of(23, 30), 100, clock.now)
        )) {
            manager.updateBackups(server, schedule);
            assertEquals(schedule, load().automaticBackups().schedule());
        }
    }

    @Test
    void replacesDamagedValues() throws Exception {
        LocalTime time = BackupSchedule.DEFAULT_TIME;
        assertEquals(
                BackupSchedule.daily(time, 10, null),
                load("{\"time\": \"25:99\", \"keep\": \"many\", \"since\": \"yesterday\"}")
        );
        assertEquals(
                BackupSchedule.weekly(Set.of(DayOfWeek.SUNDAY), time, 5, null),
                load("{\"time\": \"04:00\", \"days\": [\"SUNDAY\", \"NODAY\", 3], \"keep\": 5}")
        );
        for (String days : List.of("[]", "[\"NODAY\"]", "5", "{}")) {
            assertEquals(
                    BackupSchedule.weekly(BackupSchedule.DEFAULT_DAYS, time, 5, null),
                    load("{\"time\": \"04:00\", \"days\": " + days + ", \"keep\": 5}")
            );
        }
        // A number that is too large must not turn into a small one, which would delete backups.
        assertEquals(new BackupSchedule(6, Integer.MAX_VALUE), load("{\"intervalHours\": 6, \"keep\": 4294967297}"));
        assertEquals(new BackupSchedule(6, 10), load("{\"intervalHours\": 6, \"keep\": -1}"));
        for (String value : List.of("null", "5", "[]", "\"\"", "{}", "{\"intervalHours\": [6]}")) {
            assertEquals(BackupSchedule.OFF, load(value));
        }
        assertEquals(server.profile(), load().profile());
    }

    private Server load() throws IOException {
        return new ServerManager(AppStorage.inHome(home), Configuration.defaults()).servers().getFirst();
    }

    private BackupSchedule load(String saved) throws IOException {
        Files.writeString(
                home.resolve(".spawnkeeper/backups.json"),
                "{\"" + server.profile().id() + "\": " + saved + "}"
        );
        return load().automaticBackups().schedule();
    }
}
