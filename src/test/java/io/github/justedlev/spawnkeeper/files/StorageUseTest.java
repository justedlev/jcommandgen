package io.github.justedlev.spawnkeeper.files;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.opentest4j.TestAbortedException;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Optional;
import java.util.OptionalLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StorageUseTest {

    @TempDir
    Path temporary;

    private Path server;
    private Path disk;

    @BeforeEach
    void createDirectories() throws IOException {
        server = Files.createDirectory(temporary.resolve("server"));
        disk = Files.createDirectory(temporary.resolve("disk"));
    }

    @Test
    void measuresGroups() throws Exception {
        Files.writeString(server.resolve("server.properties"), "level-name=main");
        write(server.resolve("main/region/deep/r.mca"), 1000);
        write(server.resolve("main_nether/level.dat"), 200);
        // From a plugin for several worlds.
        write(server.resolve("lobby/level.dat"), 30);
        write(server.resolve("world/notes.txt"), 7);
        write(server.resolve("backups/world-1.zip"), 5000);
        write(server.resolve("backups/before-restore-1/main/level.dat"), 400);

        StorageUse use = StorageUse.measure(server);
        assertEquals(OptionalLong.of(1230), use.worlds());
        assertEquals(OptionalLong.of(5400), use.backups());
        assertEquals(OptionalLong.of(1230 + 5400 + 7 + 15), use.total());
        assertTrue(use.free().orElseThrow() > 0);
    }

    @Test
    void knowsNoWorldBeforeTheFirstStart() throws Exception {
        write(server.resolve("server.jar"), 10);
        StorageUse use = StorageUse.measure(server);
        assertEquals(OptionalLong.empty(), use.worlds());
        assertEquals(OptionalLong.of(0), use.backups());
        assertEquals(OptionalLong.of(10), use.total());
    }

    @Test
    void doesNotFollowLinks() throws Exception {
        write(disk.resolve("world/level.dat"), 100_000);
        write(disk.resolve("backups/world-1.zip"), 100_000);
        write(server.resolve("world_nether/level.dat"), 50);
        link(server.resolve("world"), disk.resolve("world"));
        link(server.resolve("backups"), disk.resolve("backups"));
        link(server.resolve("world_nether/loop"), server);

        StorageUse use = StorageUse.measure(server);
        // A part of the worlds would look like the size of all.
        assertEquals(OptionalLong.empty(), use.worlds());
        assertEquals(OptionalLong.empty(), use.backups());
        assertTrue(use.total().orElseThrow() < 100_000);

        // A broken link is still a link.
        Files.move(disk.resolve("world"), disk.resolve("moved"));
        assertEquals(OptionalLong.empty(), StorageUse.measure(server).worlds());
    }

    @Test
    void measuresServerBehindLink() throws Exception {
        write(server.resolve("world/level.dat"), 100);
        link(temporary.resolve("link"), server);
        assertEquals(OptionalLong.of(100), StorageUse.measure(temporary.resolve("link")).worlds());
    }

    @Test
    void knowsNothingAboutDeletedServer() throws Exception {
        Files.delete(server);
        assertEquals(StorageUse.UNKNOWN, StorageUse.measure(server));
        assertEquals(0, FileTree.size(server));
    }

    /**
     * Files come and go while a server runs.
     */
    @Test
    void survivesDisappearingFiles() throws Exception {
        write(server.resolve("world/level.dat"), 100);
        Thread writer = new Thread(() -> {
            try {
                while (!Thread.interrupted()) {
                    write(server.resolve("world/region/r.mca"), 10);
                    write(server.resolve("session.tmp"), 10);
                    FileTree.delete(server.resolve("world/region"), new ArrayList<>());
                    Files.deleteIfExists(server.resolve("session.tmp"));
                }
            } catch (IOException e) {
                // Windows can refuse to create a file whose folder is just being deleted.
            }
        });
        writer.start();
        try {
            for (int i = 0; i < 300; i++) {
                long worlds = StorageUse.measure(server).worlds().orElseThrow();
                assertTrue(worlds == 100 || worlds == 110, () -> "Unexpected size " + worlds);
            }
        } finally {
            writer.interrupt();
            writer.join();
        }
    }

    @Test
    void stopsWhenInterrupted() throws Exception {
        write(server.resolve("world/level.dat"), 100);
        Thread.currentThread().interrupt();
        try {
            assertThrows(InterruptedIOException.class, () -> StorageUse.measure(server));
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    void findsLastBackup() throws Exception {
        assertEquals(Optional.empty(), Backups.last(server));
        Instant time = Instant.parse("2026-01-02T03:04:05Z");
        backup("world-2026-01-01_00-00-00.zip", time.minusSeconds(60));
        backup("auto-2026-01-02_03-04-05.zip", time);
        // Neither of them can be restored.
        backup("world-2026-01-03_00-00-00.zip.tmp", time.plusSeconds(60));
        Path replaced = Files.createDirectory(server.resolve("backups/before-restore-2026-01-04_00-00-00"));
        Files.setLastModifiedTime(replaced, FileTime.from(time.plusSeconds(120)));
        assertEquals(Optional.of(time), Backups.last(server));
    }

    private void backup(String name, Instant time) throws IOException {
        Path file = server.resolve("backups").resolve(name);
        write(file, 1);
        Files.setLastModifiedTime(file, FileTime.from(time));
    }

    private static void write(Path file, int size) throws IOException {
        Files.createDirectories(file.getParent());
        Files.write(file, new byte[size]);
    }

    private static void link(Path link, Path target) throws IOException {
        try {
            Files.createSymbolicLink(link, target);
        } catch (FileSystemException e) {
            throw new TestAbortedException("This Windows account cannot create symbolic links", e);
        }
    }
}
