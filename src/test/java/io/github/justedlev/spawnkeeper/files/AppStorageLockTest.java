package io.github.justedlev.spawnkeeper.files;

import io.github.justedlev.spawnkeeper.UserException;
import io.github.justedlev.spawnkeeper.server.LaunchCommand;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Uses real processes, because locks belong to a process and must disappear with it.
 */
@Timeout(60)
class AppStorageLockTest {

    private static final String LOCKED = "locked";

    @TempDir
    Path directory;

    private final List<Process> copies = new ArrayList<>();

    @AfterEach
    void closeCopies() throws InterruptedException {
        for (Process copy : copies) {
            kill(copy);
        }
    }

    @Test
    void refusesSecondCopyUntilFirstEnds() throws Exception {
        Process first = start("home", directory);
        assertEquals(LOCKED, answer(first));
        assertEquals("error.already-open", answer(start("home", directory)));
        // The refused copy must not release the lock of the first one.
        assertEquals("error.already-open", answer(start("home", directory)));

        kill(first);
        assertEquals(LOCKED, answer(start("home", directory)));
    }

    @Test
    void separateDataFoldersCanBeOpenTogether() throws Exception {
        assertEquals(LOCKED, answer(start("home", directory)));
        assertEquals(LOCKED, answer(start("home", directory.resolve("other"))));
        assertEquals(LOCKED, answer(start("portable", directory)));
        assertEquals("error.already-open", answer(start("portable", directory)));
    }

    @Test
    void reportsFolderThatCannotBeUsed() throws IOException {
        Files.writeString(directory.resolve(".spawnkeeper"), "a file instead of a folder");
        assertEquals(
                "error.data.read-only",
                assertThrows(UserException.class, AppStorage.inHome(directory)::lock).key()
        );
    }

    private Process start(String version, Path folder) throws IOException {
        Process copy = new ProcessBuilder(
                LaunchCommand.defaultJava(), "-cp", System.getProperty("java.class.path"),
                Copy.class.getName(), version, folder.toString()
        )
                .redirectError(ProcessBuilder.Redirect.INHERIT)
                .start();
        copies.add(copy);
        return copy;
    }

    private static String answer(Process copy) throws IOException {
        return new BufferedReader(new InputStreamReader(copy.getInputStream())).readLine();
    }

    private static void kill(Process copy) throws InterruptedException {
        copy.destroyForcibly().waitFor();
    }

    /**
     * A copy of the application that locks its data and then stays open until it is killed.
     */
    static final class Copy {

        public static void main(String[] args) throws Exception {
            Path folder = Path.of(args[1]);
            AppStorage storage = args[0].equals("portable") ? AppStorage.portable(folder) : AppStorage.inHome(folder);
            try {
                storage.lock();
                System.out.println(LOCKED);
            } catch (UserException e) {
                System.out.println(e.key());
            }
            // Ends with the test process if that is killed first.
            System.in.read();
        }
    }
}
