package io.github.justedlev.spawnkeeper.files;

import io.github.justedlev.spawnkeeper.UserException;
import io.github.justedlev.spawnkeeper.files.Backups.Backup;
import io.github.justedlev.spawnkeeper.files.Backups.Kind;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.opentest4j.TestAbortedException;

import java.io.File;
import java.io.IOException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

@Timeout(30)
class BackupDeletionTest {

    private static final String REPLACED = "before-restore-2026-01-02_03-04-05";

    @TempDir
    Path temporary;

    private Path server;
    private Path backups;
    private Path disk;

    @BeforeEach
    void createDirectories() throws IOException {
        server = Files.createDirectory(temporary.resolve("server"));
        backups = Files.createDirectory(server.resolve("backups"));
        disk = Files.createDirectory(temporary.resolve("disk"));
    }

    @Test
    void listsArchivesAndReplacedWorldsWithTheirSizes() throws Exception {
        write(server.resolve("world/region/r.mca"), "12345");
        write(server.resolve("world/level.dat"), "123");
        Path archive = Backups.create(server);
        Backups.restore(server, archive);
        Files.setLastModifiedTime(archive, FileTime.from(Instant.EPOCH));

        List<Backup> found = Backups.list(server);
        assertEquals(List.of(Kind.REPLACED_WORLD, Kind.ARCHIVE), found.stream().map(Backup::kind).toList());
        assertEquals(8, found.get(0).size());
        assertEquals(archive, found.get(1).file());
        assertEquals(Files.size(archive), found.get(1).size());
    }

    @Test
    void recognizesOnlyExactNamesAsAutomatic() throws Exception {
        write(server.resolve("world/level.dat"), "123");
        LocalDateTime time = LocalDateTime.of(2026, 1, 2, 3, 4, 5);
        Path first = Backups.createAutomatic(server, time);
        Path second = Backups.createAutomatic(server, time);
        assertEquals("auto-2026-01-02_03-04-05-2.zip", second.getFileName().toString());
        Path manual = Backups.create(server);
        List<Path> others = List.of(
                manual,
                write(backups.resolve("auto-.zip"), "zip"),
                write(backups.resolve("auto-2026-99-02_03-04-05.zip"), "zip"),
                write(backups.resolve("my auto-2026-01-02_03-04-05.zip"), "zip"),
                write(backups.resolve("auto-2026-01-02_03-04-05 keep.zip"), "zip")
        );
        write(backups.resolve("auto-2020-01-02_03-04-05.zip/file"), "a folder");

        for (Backup backup : Backups.list(server)) {
            assertEquals(others.contains(backup.file()) ? Kind.ARCHIVE : Kind.AUTOMATIC, backup.kind());
        }
        Backups.deleteOldAutomatic(server, second, 1);
        assertFalse(Files.exists(first));
        assertTrue(Files.exists(second));
        assertTrue(others.stream().allMatch(Files::exists));
        assertTrue(Files.exists(backups.resolve("auto-2020-01-02_03-04-05.zip/file")));
    }

    @Test
    void listsNothingElse() throws Exception {
        write(backups.resolve("notes.txt"), "notes");
        write(backups.resolve("world-2026-01-02_03-04-05.zip.tmp"), "unfinished");
        write(backups.resolve("folder.zip/file"), "folder");
        write(backups.resolve("before-restore-mine/file"), "mine");
        write(backups.resolve(".spawnkeeper-restore-1/file"), "unfinished");
        write(backups.resolve("before-restore-2026-01-02_03-04-06"), "a file");
        assertEquals(List.of(), Backups.list(server));
    }

    @Test
    void deletesOnlyTheGivenBackup() throws Exception {
        Path archive = write(backups.resolve("my world.zip"), "zip");
        Path other = write(backups.resolve("other.zip"), "zip");
        write(backups.resolve(REPLACED + "/world/region/r.mca"), "one");
        write(backups.resolve(REPLACED + "-2/world/region/r.mca"), "two");

        Backups.delete(server, archive);
        Backups.delete(server, backups.resolve(REPLACED));
        assertFalse(Files.exists(archive));
        assertFalse(Files.exists(backups.resolve(REPLACED)));
        assertTrue(Files.exists(other));
        assertTrue(Files.exists(backups.resolve(REPLACED + "-2/world/region/r.mca")));

        // Deleting it again is not a problem.
        Backups.delete(server, archive);
    }

    @Test
    void refusesWhatIsNotABackupOfThisServer() throws Exception {
        write(server.resolve("world/level.dat"), "world");
        write(server.resolve("mods.zip"), "mods");
        write(server.resolve(REPLACED + "/level.dat"), "elsewhere");
        write(disk.resolve("backups/world.zip"), "other server");
        write(backups.resolve("notes.txt"), "notes");
        write(backups.resolve("folder.zip/file"), "folder");
        write(backups.resolve("before-restore-mine/file"), "mine");
        write(backups.resolve(REPLACED + "/world/data.zip"), "inside");
        for (Path file : List.of(
                server, backups, server.resolve("world"), server.resolve("mods.zip"),
                server.resolve(REPLACED), disk.resolve("backups/world.zip"), backups.resolve("notes.txt"),
                backups.resolve("folder.zip"), backups.resolve("before-restore-mine"), backups.resolve(".."),
                backups.resolve("."), backups.resolve("../mods.zip"), backups.resolve(REPLACED + "/world/data.zip")
        )) {
            UserException error = assertThrows(
                    UserException.class,
                    () -> Backups.delete(server, file),
                    file.toString()
            );
            assertEquals("error.backup.unknown", error.key());
            assertTrue(Files.exists(file), file.toString());
        }
    }

    @Test
    void deletesLinksButNotWhatTheyLeadTo() throws Exception {
        Path level = write(disk.resolve("world/level.dat"), "a large world");
        Path region = write(disk.resolve("region/r.mca"), "region");
        Path icon = write(disk.resolve("icon.png"), "icon");
        Path replaced = backups.resolve(REPLACED);
        write(replaced.resolve("world_nether/level.dat"), "nether");
        link(replaced.resolve("world"), disk.resolve("world"));
        link(replaced.resolve("world_nether/region"), disk.resolve("region"));
        link(replaced.resolve("world_nether/icon.png"), icon);
        link(replaced.resolve("world_nether/broken"), disk.resolve("missing"));
        link(replaced.resolve("world_nether/loop"), replaced);

        // Only the size of the links themselves may be added, which depends on the system.
        Files.write(disk.resolve("world/region.mca"), new byte[1024 * 1024]);
        long size = Backups.list(server).get(0).size();
        assertTrue(size >= 6 && size < 1024 * 1024, "Size: " + size);

        Backups.delete(server, replaced);
        assertFalse(Files.exists(replaced, LinkOption.NOFOLLOW_LINKS));
        for (Path file : List.of(level, region, icon)) {
            assertTrue(Files.exists(file), file.toString());
        }
    }

    @Test
    void treatsLinksInTheBackupsFolderSafely() throws Exception {
        Path archive = write(disk.resolve("archive.zip"), "zip");
        Path level = write(disk.resolve("world/level.dat"), "world");
        Path linkedArchive = backups.resolve("linked.zip");
        Path linkedFolder = backups.resolve(REPLACED);
        link(linkedArchive, archive);
        link(backups.resolve("broken.zip"), disk.resolve("missing.zip"));
        link(linkedFolder, disk.resolve("world"));
        assertEquals(2, Backups.list(server).size());

        Backups.delete(server, linkedArchive);
        Backups.delete(server, backups.resolve("broken.zip"));
        assertEquals(
                "error.backup.unknown",
                assertThrows(UserException.class, () -> Backups.delete(server, linkedFolder)).key()
        );
        assertEquals(List.of(), Backups.list(server));
        assertTrue(Files.exists(archive));
        assertTrue(Files.exists(level));
    }

    @Test
    void worksInLinkedBackupsFolder() throws Exception {
        Files.delete(backups);
        write(disk.resolve(REPLACED + "/world/level.dat"), "world");
        link(backups, disk);
        Backups.delete(server, Backups.list(server).get(0).file());
        assertFalse(Files.exists(disk.resolve(REPLACED)));
        assertTrue(Files.exists(disk));
    }

    @Test
    void keepsReplacedWorldThatIsUsedThroughLevelName() throws Exception {
        Path level = write(backups.resolve(REPLACED + "/world/level.dat"), "world");
        write(server.resolve("server.properties"), "level-name=backups/" + REPLACED + "/world\n");
        assertInUse(level);
    }

    @Test
    void keepsReplacedWorldThatIsUsedThroughLink() throws Exception {
        Path level = write(backups.resolve(REPLACED + "/world_nether/level.dat"), "world");
        link(server.resolve("world_nether"), level.getParent());
        assertInUse(level);
    }

    @Test
    void reportsFilesThatCannotBeDeletedAndDeletesTheRest() throws Exception {
        assumeTrue(Files.getFileStore(temporary).supportsFileAttributeView("posix"));
        assumeFalse("root".equals(System.getProperty("user.name")), "Permissions do not stop root");
        Path replaced = backups.resolve(REPLACED);
        Path locked = write(replaced.resolve("world/locked/r.mca"), "locked");
        Path other = write(replaced.resolve("world/region/r.mca"), "other");
        Files.setPosixFilePermissions(locked.getParent(), PosixFilePermissions.fromString("r-xr-xr-x"));
        try {
            UserException error = assertThrows(UserException.class, () -> Backups.delete(server, replaced));
            assertEquals("error.backup.delete", error.key());
            assertArrayEquals(new Object[]{1, locked}, error.arguments());
            assertTrue(Files.exists(locked));
            assertFalse(Files.exists(other));
            assertEquals(1, Backups.list(server).size());
        } finally {
            Files.setPosixFilePermissions(locked.getParent(), PosixFilePermissions.fromString("rwxr-xr-x"));
        }
        Backups.delete(server, replaced);
        assertFalse(Files.exists(replaced));
    }

    private void assertInUse(Path level) {
        UserException error = assertThrows(
                UserException.class,
                () -> Backups.delete(server, backups.resolve(REPLACED))
        );
        assertEquals("error.backup.in-use", error.key());
        assertTrue(Files.exists(level));
    }

    private static Path write(Path file, String content) throws IOException {
        Files.createDirectories(file.getParent());
        return Files.writeString(file, content);
    }

    private static void link(Path link, Path target) throws IOException {
        try {
            Files.createSymbolicLink(link, target);
        } catch (FileSystemException e) {
            // Windows only allows this for administrators and in developer mode.
            if (File.separatorChar == '\\') {
                throw new TestAbortedException("Links cannot be created here", e);
            }
            throw e;
        }
    }
}
