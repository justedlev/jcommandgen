package io.github.justedlev.spawnkeeper.files;

import io.github.justedlev.spawnkeeper.UserException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FolderOpenerTest {

    private static final Duration WAIT = Duration.ofSeconds(30);
    private static final List<String> MISSING = List.of("spawnkeeper-no-such-program");

    @TempDir
    Path directory;

    @Test
    void reportsMissingFolder() throws Exception {
        Path missing = directory.resolve("missing");
        UserException error = assertThrows(UserException.class, () -> FolderOpener.open(missing, WAIT));
        assertEquals("error.folder.missing", error.key());
        assertArrayEquals(new Object[]{missing}, error.arguments());

        Path file = Files.createFile(directory.resolve("file"));
        assertEquals(
                "error.folder.missing",
                assertThrows(UserException.class, () -> FolderOpener.open(file, WAIT)).key()
        );
    }

    @Test
    void quotesWindowsPaths() {
        assertEquals(
                List.of("explorer.exe", "\"C:\\Мои серверы, 2\""),
                FolderOpener.windowsCommand("C:\\Мои серверы, 2")
        );
        assertEquals(List.of("explorer.exe", "D:\\"), FolderOpener.windowsCommand("D:\\"));
    }

    @Test
    void passesLinuxPathsUnchanged() {
        for (List<String> command : FolderOpener.linuxCommands("/srv/Мои серверы 100%")) {
            assertEquals("/srv/Мои серверы 100%", command.get(command.size() - 1));
        }
    }

    @Test
    void triesNextCommandAfterFailure() throws Exception {
        List<String> working = List.of(java(), "-version");
        List<String> failing = List.of(java(), "--no-such-option");
        assertTrue(FolderOpener.runFirstWorking(List.of(MISSING, failing, working), WAIT));
        assertFalse(FolderOpener.runFirstWorking(List.of(MISSING, failing), WAIT));
    }

    @Test
    @EnabledOnOs(OS.LINUX)
    void doesNotWaitForFileManagerToClose() throws Exception {
        long start = System.nanoTime();
        assertTrue(FolderOpener.runFirstWorking(List.of(List.of("sleep", "5")), Duration.ofMillis(100)));
        assertTrue(System.nanoTime() - start < Duration.ofSeconds(4).toNanos());
    }

    private static String java() {
        return Path.of(System.getProperty("java.home"), "bin", "java").toString();
    }
}
