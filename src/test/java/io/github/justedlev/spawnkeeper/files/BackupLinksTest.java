package io.github.justedlev.spawnkeeper.files;

import io.github.justedlev.spawnkeeper.UserException;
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
import java.util.Set;
import java.util.TreeSet;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Worlds that are links or contain links.
 */
@Timeout(30)
class BackupLinksTest {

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
    void backsUpLinkedWorldAndRestoresItWithoutTouchingTheTarget() throws Exception {
        write(disk.resolve("world/region/r.mca"), "one");
        write(disk.resolve("world/session.lock"), "");
        link(server.resolve("world"), disk.resolve("world"));
        Path backup = Backups.create(server);
        assertEquals(Set.of("world/region/r.mca"), files(backup));

        write(disk.resolve("world/region/r.mca"), "two");
        Backups.restore(server, backup);

        assertTrue(Files.isDirectory(server.resolve("world"), LinkOption.NOFOLLOW_LINKS));
        assertEquals("one", Files.readString(server.resolve("world/region/r.mca")));
        assertEquals("two", Files.readString(disk.resolve("world/region/r.mca")));
        Path previous = previous().resolve("world");
        assertTrue(Files.isSymbolicLink(previous));
        assertEquals("two", Files.readString(previous.resolve("region/r.mca")));
    }

    @Test
    void relativeLinkWorksAgainAfterMovingItBack() throws Exception {
        write(disk.resolve("world/level.dat"), "one");
        link(server.resolve("world"), Path.of("..", "disk", "world"));
        Backups.restore(server, Backups.create(server));

        Files.move(server.resolve("world"), server.resolve("restored"));
        Files.move(previous().resolve("world"), server.resolve("world"));
        assertEquals("one", Files.readString(server.resolve("world/level.dat")));
    }

    @Test
    void includesFilesBehindLinksInsideTheWorld() throws Exception {
        write(server.resolve("world/level.dat"), "level");
        write(disk.resolve("region/r.mca"), "one");
        write(disk.resolve("icon.png"), "icon");
        link(server.resolve("world/region"), disk.resolve("region"));
        link(server.resolve("world/icon.png"), disk.resolve("icon.png"));
        Path backup = Backups.create(server);
        assertEquals(Set.of("world/level.dat", "world/region/r.mca", "world/icon.png"), files(backup));

        write(disk.resolve("region/r.mca"), "two");
        Backups.restore(server, backup);
        assertFalse(Files.isSymbolicLink(server.resolve("world/region")));
        assertEquals("one", Files.readString(server.resolve("world/region/r.mca")));
        assertEquals("two", Files.readString(disk.resolve("region/r.mca")));
        assertEquals("two", Files.readString(previous().resolve("world/region/r.mca")));
    }

    @Test
    void refusesBrokenLinks() throws Exception {
        write(server.resolve("world/level.dat"), "level");
        link(server.resolve("world/region"), disk.resolve("missing"));
        assertRefused("error.backup.link-broken", server.resolve("world/region"));

        // The other dimensions alone would not be a complete backup.
        Files.move(server.resolve("world"), server.resolve("world_nether"));
        Files.delete(server.resolve("world_nether/region"));
        link(server.resolve("world"), disk.resolve("missing"));
        assertRefused("error.backup.link-broken", server.resolve("world"));
    }

    @Test
    void refusesLinksToFoldersAroundTheWorld() throws Exception {
        write(server.resolve("world/level.dat"), "level");
        Path link = server.resolve("world/link");
        link(link, server.resolve("world"));
        assertRefused("error.backup.link-loop", link);

        Files.delete(link);
        link(link, server);
        assertRefused("error.backup.link-loop", null);
    }

    @Test
    void refusesLinksToTheBackups() throws Exception {
        write(disk.resolve("world/level.dat"), "level");
        link(server.resolve("world"), disk.resolve("world"));
        Files.createDirectory(server.resolve("backups"));
        link(disk.resolve("world/link"), server.resolve("backups"));
        assertRefused("error.backup.link-loop", server.resolve("world/link"));
    }

    @Test
    void restoreReplacesBrokenLink() throws Exception {
        write(server.resolve("world/level.dat"), "one");
        Path backup = Backups.create(server);
        Files.move(server.resolve("world"), disk.resolve("world"));
        link(server.resolve("world"), disk.resolve("missing"));

        Backups.restore(server, backup);
        assertEquals("one", Files.readString(server.resolve("world/level.dat")));
        assertEquals(disk.resolve("missing"), Files.readSymbolicLink(previous().resolve("world")));
    }

    @Test
    void failedRestoreKeepsLink() throws Exception {
        write(disk.resolve("world/level.dat"), "current");
        link(server.resolve("world"), disk.resolve("world"));
        Path empty = Files.createDirectory(server.resolve("backups")).resolve("empty.zip");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(empty))) {
            zip.putNextEntry(new ZipEntry("world/"));
        }
        assertEquals(
                "error.backup.empty",
                assertThrows(UserException.class, () -> Backups.restore(server, empty)).key()
        );
        assertTrue(Files.isSymbolicLink(server.resolve("world")));
        assertEquals("current", Files.readString(server.resolve("world/level.dat")));
    }

    @Test
    void refusesWorldWithoutFiles() throws Exception {
        Files.createDirectories(server.resolve("world/region"));
        write(server.resolve("world/session.lock"), "");
        assertRefused("error.backup.no-world", null);
    }

    private void assertRefused(String key, Path link) throws IOException {
        UserException error = assertThrows(UserException.class, () -> Backups.create(server));
        assertEquals(key, error.key());
        if (link != null) {
            assertArrayEquals(new Object[]{link}, error.arguments());
        }
        try (var files = Files.list(server.resolve("backups"))) {
            assertEquals(0, files.count());
        }
    }

    private Path previous() throws IOException {
        try (var files = Files.list(server.resolve("backups"))) {
            return files.filter(Files::isDirectory).findFirst().orElseThrow();
        }
    }

    private static Set<String> files(Path archive) throws IOException {
        Set<String> names = new TreeSet<>();
        try (ZipFile zip = new ZipFile(archive.toFile())) {
            zip.stream().filter(entry -> !entry.isDirectory()).forEach(entry -> names.add(entry.getName()));
        }
        return names;
    }

    private static void write(Path file, String content) throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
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
