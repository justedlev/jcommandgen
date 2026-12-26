package io.github.justedlev.spawnkeeper.server;

import io.github.justedlev.spawnkeeper.Configuration;
import io.github.justedlev.spawnkeeper.UserException;
import io.github.justedlev.spawnkeeper.files.AppStorage;
import io.github.justedlev.spawnkeeper.files.Eula;
import io.github.justedlev.spawnkeeper.files.LogFile;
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
import java.util.List;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The main events of a server are in the log file, and nothing private is.
 */
@Timeout(60)
class EventLogTest {

    private static final String ID = "3f2a9c1e";

    @TempDir
    Path home;

    private Path folder;
    private LogFile log;
    private ServerManager manager;
    private Server server;

    @BeforeEach
    void setUp() throws Exception {
        log = LogFile.start(home.resolve("log"), "logging.level=DEBUG");
        folder = Files.createDirectory(home.resolve("Folder of Anna"));
        manager = new ServerManager(AppStorage.inHome(home), Configuration.defaults());
        ServerProfile created = ServerProfile.create("Server of Anna", FakeServer.createJar(folder));
        server = manager.add(new ServerProfile(
                ID + "-0000-4000-8000-000000000000", created.name(),
                created.directory(), created.jarName(), 512, 512, "", "-Dtoken=hunter2", "", false, false, true
        ));
        Eula.setAccepted(folder, true);
        Files.writeString(folder.resolve("server.properties"), "rcon.password=hunter2\nserver-ip=\n");
        Files.writeString(Files.createDirectory(folder.resolve("world")).resolve("level.dat"), "world");
    }

    @AfterEach
    void tearDown() throws Exception {
        server.process().kill();
        await(() -> !server.process().state().isActive());
        String text = log.read();
        log.close();
        for (String secret : List.of("Anna", "hunter2", "Steve", "192.0.2.7", home.toString())) {
            assertFalse(text.contains(secret), text);
        }
    }

    private static void await(BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(20).toNanos();
        while (!condition.getAsBoolean()) {
            assertTrue(System.nanoTime() < deadline, "Timed out");
            Thread.sleep(20);
        }
    }

    private void awaitRunning() throws InterruptedException {
        await(() -> server.process().state() == ServerState.RUNNING);
    }

    private void assertLogged(String level, String type, String message) throws IOException {
        String text = log.read();
        assertTrue(
                text.lines().anyMatch(line -> line.contains(" " + level + " ") && line.contains("." + type + " ")
                        && line.contains(" : Server " + ID + ": " + message)), () -> message + "\n" + text
        );
    }

    @Test
    void logsLifeOfServer() throws Exception {
        assertLogged("INFO", "ServerManager", "added to the list");
        server.start();
        awaitRunning();
        assertLogged("INFO", "ServerProcess", "started, process ");
        assertLogged("INFO", "ServerProcess", "ready");
        server.process().send("Steve[/192.0.2.7:50000] logged in");
        server.process().send("Steve joined the game");
        await(() -> server.process().players().equals(List.of("Steve")));

        server.process().send("crash");
        await(() -> server.process().automaticRestarts() == 1);
        awaitRunning();
        assertLogged("WARN", "ServerProcess", "crashed, exit code 3");
        assertLogged("INFO", "ServerProcess", "automatic restart 1 of 3");

        server.restart();
        assertLogged("INFO", "ServerProcess", "stopping for a restart");
        await(() -> server.process().state() != ServerState.STOPPING);
        awaitRunning();
        server.process().stop();
        await(() -> !server.process().state().isActive());
        assertLogged("INFO", "ServerProcess", "stopping");
        assertLogged("INFO", "ServerProcess", "stopped, exit code 0");

        manager.delete(server, manager.inspectFiles(server));
        assertLogged("INFO", "ServerManager", "deleted with its files");
    }

    @Test
    void logsFailedRestart() throws Exception {
        server.start();
        awaitRunning();
        Eula.setAccepted(folder, false);
        server.process().send("crash");
        await(() -> server.process().state() == ServerState.CRASHED);
        assertLogged("WARN", "ServerProcess", "the restart failed: error.eula");
    }

    @Test
    void logsBackups() throws Exception {
        Path backup = WorldBackup.create(server);
        assertLogged("INFO", "WorldBackup", "created the backup " + backup.getFileName());
        Path renamed = Files.move(backup, backup.resolveSibling("World of Anna.zip"));
        WorldBackup.restore(server, renamed);
        assertLogged("INFO", "WorldBackup", "restored the backup (name chosen by the user)");
        WorldBackup.restoreAndDeleteCurrent(server, renamed);
        assertLogged(
                "INFO", "WorldBackup",
                "restored the backup (name chosen by the user) without keeping the replaced world"
        );
        WorldBackup.delete(server, renamed);
        assertLogged("INFO", "WorldBackup", "deleted the backup (name chosen by the user)");

        assertThrows(IOException.class, () -> WorldBackup.restore(server, renamed));
        assertLogged("WARN", "WorldBackup", "the backup was not restored: java.nio.file.NoSuchFileException");
        assertThrows(UserException.class, () -> WorldBackup.delete(server, folder.resolve("world")));
        assertLogged("WARN", "WorldBackup", "the backup was not deleted: error.backup.unknown");
        Files.delete(folder.resolve("world/level.dat"));
        assertThrows(UserException.class, () -> WorldBackup.create(server));
        assertLogged("WARN", "WorldBackup", "the backup failed: error.backup.no-world");
    }

    @Test
    void logsAutomaticBackups() throws Exception {
        BackupScheduler scheduler = new BackupScheduler(Clock.systemDefaultZone(), Duration.ofNanos(1));
        manager.updateBackups(server, new BackupSchedule(1, 1));
        server.start();
        awaitRunning();
        assertNotNull(WorldBackup.createAutomatic(server, Clock.systemDefaultZone()));
        assertLogged("DEBUG", "ServerProcess", "saved its world");
        assertLogged("INFO", "WorldBackup", "created the automatic backup auto-");
        assertNotNull(WorldBackup.createAutomatic(server, Clock.systemDefaultZone()));
        assertLogged("INFO", "WorldBackup", "deleted old automatic backups: 1");

        for (Path file : List.of(folder.resolve("world/level.dat"), folder.resolve("world"))) {
            Files.delete(file);
        }
        server.automaticBackups().setLastAttempt(null);
        server.automaticBackups().setSchedule(new BackupSchedule(1, 1));
        try (var backups = Files.list(folder.resolve("backups"))) {
            for (Path file : backups.toList()) {
                Files.delete(file);
            }
        }
        scheduler.check(List.of(server));
        assertLogged("WARN", "BackupScheduler", "the automatic backup failed: error.backup.no-world");
    }

    @Test
    void logsRemovalFromList() throws Exception {
        manager.remove(server);
        assertLogged("INFO", "ServerManager", "removed from the list, its files stay");
        assertTrue(Files.exists(folder));
    }

    /**
     * A folder that disappears or a full disk must not stop a server.
     */
    @Test
    void worksAfterLogWasClosed() throws Exception {
        String text = log.read();
        log.close();
        server.start();
        awaitRunning();
        assertEquals(text, log.read());
    }
}
