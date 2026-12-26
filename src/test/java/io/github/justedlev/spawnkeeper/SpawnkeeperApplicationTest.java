package io.github.justedlev.spawnkeeper;

import io.github.justedlev.spawnkeeper.files.AppStorage;
import io.github.justedlev.spawnkeeper.files.LogFile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SpawnkeeperApplicationTest {

    @TempDir
    Path home;

    @Test
    void logsStartProblemsAndEnd() throws Exception {
        AppStorage storage = AppStorage.inHome(home);
        Files.createDirectories(storage.logDirectory());
        Files.writeString(storage.configurationFiles().get(1), "logging:\n  level: secret\n");
        try (LogFile log = new LogFile(storage.logDirectory())) {
            SpawnkeeperApplication.startLog(storage);
            new SpawnkeeperApplication().stop();
            List<String> lines = log.read().lines().toList();
            assertEquals(3, lines.size());
            assertTrue(
                    lines.get(0).contains("] i.g.j.s.SpawnkeeperApplication           : Spawnkeeper (development "
                            + "version) started, Java " + System.getProperty("java.version")), lines.get(0)
            );
            assertTrue(lines.get(1).contains(" WARN "), lines.get(1));
            assertTrue(lines.get(1).contains("spawnkeeper.yml: logging.level must be"), lines.get(1));
            assertTrue(lines.get(2).endsWith(": Spawnkeeper closes"), lines.get(2));
            assertFalse(log.read().contains("secret"));
        }
    }
}
