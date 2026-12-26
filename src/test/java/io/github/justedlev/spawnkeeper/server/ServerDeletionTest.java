package io.github.justedlev.spawnkeeper.server;

import io.github.justedlev.spawnkeeper.Configuration;
import io.github.justedlev.spawnkeeper.UserException;
import io.github.justedlev.spawnkeeper.files.AppStorage;
import io.github.justedlev.spawnkeeper.files.Eula;
import io.github.justedlev.spawnkeeper.files.ServerFiles;
import io.github.justedlev.spawnkeeper.model.ServerProfile;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.FileInputStream;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.abort;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

class ServerDeletionTest {

    @TempDir
    private Path temporary;
    private Path home;
    private AppStorage storage;
    private ServerManager manager;

    @BeforeEach
    void createManager() throws IOException {
        // Deletions work with real paths, and the temporary folder itself can be behind a link.
        temporary = temporary.toRealPath();
        home = Files.createDirectory(temporary.resolve("home"));
        storage = AppStorage.inHome(home);
        manager = new ServerManager(storage, Configuration.defaults());
    }

    @Test
    void deletesServerWithWorldsAndBackups() throws Exception {
        Path folder = createFiles("a");
        write(folder.resolve("creative/level.dat"));
        Server server = add(folder);
        Server other = add(createFiles("b"));

        ServerFiles.Contents contents = manager.inspectFiles(server);
        assertEquals(folder, contents.folder());
        assertEquals(List.of(), contents.kept());
        assertEquals(List.of("creative", "world", "world_nether", "backups"), names(contents.deleted()).subList(0, 4));
        manager.delete(server, contents);

        assertFalse(Files.exists(folder));
        assertTrue(Files.exists(temporary.resolve("b/world/level.dat")));
        assertEquals(List.of(other), manager.servers());
        assertEquals(List.of(other.profile()), storage.loadServers());
        assertFalse(manager.hasUnfinishedWork());
        // A backup that was requested just before the deletion must not create the folder again.
        assertThrows(UserException.class, () -> WorldBackup.create(server));
    }

    @Test
    void keepsUnrelatedFiles() throws Exception {
        Path folder = createFiles("a");
        write(folder.resolve("Photos/cat.jpg"));
        write(folder.resolve("notes.txt"));
        write(folder.resolve("other.jar"));
        Server server = add(folder);

        ServerFiles.Contents contents = manager.inspectFiles(server);
        assertEquals(List.of("Photos", "notes.txt", "other.jar"), names(contents.kept()).stream().sorted().toList());
        manager.delete(server, contents);

        assertEquals(List.of("Photos", "notes.txt", "other.jar"), list(folder));
        assertTrue(Files.exists(folder.resolve("Photos/cat.jpg")));
        assertEquals(List.of(), manager.servers());
    }

    @Test
    void doesNotGuessInFolderWithoutServerProperties() throws Exception {
        Path folder = temporary.resolve("a");
        write(folder.resolve("server.jar"));
        write(folder.resolve("config/app.conf"));
        write(folder.resolve("backups/thesis.zip"));
        write(folder.resolve("world/map.png"));
        Server server = add(folder);
        manager.delete(server, manager.inspectFiles(server));
        assertEquals(List.of("backups", "config", "world"), list(folder));
    }

    @Test
    void refusesFolderWithoutServerFiles() throws Exception {
        write(temporary.resolve("a/notes.txt"));
        assertRefused("error.delete.nothing", add(temporary.resolve("a")));
        assertRefused("error.delete.missing", add(temporary.resolve("missing")));
    }

    @Test
    void usesWorldNameFromProperties() throws Exception {
        Path folder = temporary.resolve("a");
        write(folder.resolve("server.jar"));
        write(folder.resolve("my world_nether/DIM-1/file"));
        write(folder.resolve("world/file"));
        Files.writeString(folder.resolve("server.properties"), "level-name=my world\n");
        assertEquals(List.of("world"), names(manager.inspectFiles(add(folder)).kept()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"minecraftforge/forge/1.21.1-52.1.22", "neoforged/neoforge/21.1.200"})
    void deletesStartFilesOfForge(String version) throws Exception {
        Path folder = createFiles("a");
        write(folder.resolve("libraries/net/" + version + "/unix_args.txt"));
        write(folder.resolve("forge-1.21.1-52.1.22-shim.jar"));
        write(folder.resolve("user_jvm_args.txt"));
        Files.writeString(
                folder.resolve("run.sh"),
                "#!/usr/bin/env sh\njava @user_jvm_args.txt @libraries/net/" + version + "/unix_args.txt \"$@\"\n"
        );
        Files.writeString(
                folder.resolve("run.bat"),
                "java @user_jvm_args.txt @libraries/net/" + version + "/win_args.txt %*\r\npause\r\n"
        );
        Server server = add(folder);
        manager.delete(server, manager.inspectFiles(server));
        assertFalse(Files.exists(folder));
    }

    @Test
    void deletesFilesOfQuilt() throws Exception {
        Path folder = createFiles("a");
        write(folder.resolve("quilt-server-launch.jar"));
        write(folder.resolve("quilt-server-launcher.properties"));
        write(folder.resolve(".cache/quilt_loader/remappedJars/server.jar"));
        Server server = manager.add(ServerProfile.create("A", folder.resolve("quilt-server-launch.jar")));
        manager.delete(server, manager.inspectFiles(server));
        assertFalse(Files.exists(folder));
    }

    @Test
    void keepsCacheOfOtherPrograms() throws Exception {
        Path folder = createFiles("a");
        write(folder.resolve(".cache/quilt_loader/files.zip"));
        write(folder.resolve(".cache/other/file"));
        Server server = add(folder);
        manager.delete(server, manager.inspectFiles(server));
        assertEquals(List.of(".cache"), list(folder));
    }

    @Test
    void keepsOwnScriptsAndForgeInstaller() throws Exception {
        Path folder = createFiles("a");
        Files.writeString(folder.resolve("run.sh"), "java -jar server.jar\n");
        write(folder.resolve("run.bat"));
        write(folder.resolve("forge-1.21.1-52.1.22-installer.jar"));
        Server server = add(folder);
        manager.delete(server, manager.inspectFiles(server));
        assertEquals(List.of("forge-1.21.1-52.1.22-installer.jar", "run.bat", "run.sh"), list(folder));
    }

    @Test
    void doesNotGuessForgeFilesWithoutServerProperties() throws Exception {
        Path folder = temporary.resolve("a");
        write(folder.resolve("server.jar"));
        write(folder.resolve("user_jvm_args.txt"));
        write(folder.resolve("forge-1.21.1-52.1.22-shim.jar"));
        Server server = add(folder);
        manager.delete(server, manager.inspectFiles(server));
        assertEquals(List.of("forge-1.21.1-52.1.22-shim.jar", "user_jvm_args.txt"), list(folder));
    }

    @Test
    void refusesRunningServer() throws Exception {
        Path folder = Files.createDirectory(temporary.resolve("a"));
        Eula.setAccepted(folder, true);
        Server server = manager.add(ServerProfile.create("A", FakeServer.createJar(folder)));
        ServerFiles.Contents contents = manager.inspectFiles(server);
        server.start();
        try {
            assertKey("error.server.running", () -> manager.delete(server, contents));
        } finally {
            server.process().kill();
            while (server.process().state().isActive()) {
                Thread.sleep(20);
            }
        }
        assertTrue(Files.exists(server.profile().jarPath()));
        assertEquals(List.of(server), manager.servers());
    }

    @Test
    void refusesBusyServer() throws Exception {
        Server server = add(createFiles("a"));
        ServerFiles.Contents contents = manager.inspectFiles(server);
        server.process().reserve(true);
        assertKey("error.server.busy", () -> manager.delete(server, contents));
        // The refused deletion must not end the reservation of the backup.
        assertTrue(server.isBusy());
        assertTrue(Files.exists(temporary.resolve("a/world/level.dat")));
        assertEquals(List.of(server), manager.servers());
    }

    @Test
    void refusesWorldLockedByAnotherProgram() throws Exception {
        Path folder = createFiles("a");
        Path lockFile = folder.resolve("world/session.lock");
        write(lockFile);
        Server server = add(folder);
        try (
                FileChannel channel = FileChannel.open(lockFile, StandardOpenOption.WRITE);
                FileLock lock = channel.lock()
        ) {
            assertTrue(lock.isValid());
            assertRefused("error.delete.in-use", server);
        }
        manager.delete(server, manager.inspectFiles(server));
        assertFalse(Files.exists(folder));
    }

    @Test
    void refusesFolderOfAnotherServer() throws Exception {
        Path folder = createFiles("a");
        Server outer = add(folder);
        Server inner = add(createFiles("a/plugins/inner"));
        assertRefused("error.delete.shared", outer);
        // The inner server can be deleted, because this does not touch the other one.
        manager.delete(inner, manager.inspectFiles(inner));
        assertTrue(Files.exists(folder.resolve("world/level.dat")));
        manager.delete(outer, manager.inspectFiles(outer));
        assertFalse(Files.exists(folder));
    }

    @Test
    void recognizesSharedFolderBehindLink() throws Exception {
        Server server = add(createFiles("real/a"));
        link(temporary.resolve("alias"), temporary.resolve("real"));
        add(temporary.resolve("alias/a"));
        assertRefused("error.delete.shared", server);
    }

    @ParameterizedTest
    @ValueSource(strings = {"home", "home/.spawnkeeper", "home/Spawnkeeper", "home/Downloads", "."})
    void refusesBroadFolders(String name) throws Exception {
        Server server = add(createFiles(name));
        assertRefused("error.delete.folder", server);
        assertTrue(Files.exists(temporary.resolve(name).resolve("world/level.dat")));
    }

    @Test
    void refusesFoldersOfPortableVersion() throws Exception {
        AppStorage portable = AppStorage.portable(home);
        manager = new ServerManager(portable, Configuration.defaults());
        assertRefused("error.delete.folder", add(createFiles("home")));
        assertRefused("error.delete.folder", add(createFiles("home/servers")));
        assertTrue(portable.protectedFolders().contains(Path.of(System.getProperty("user.home"))));
        Server server = add(createFiles("home/servers/a"));
        // The folder is shared with the servers around it, but it only contains this one.
        manager.delete(server, manager.inspectFiles(server));
        assertFalse(Files.exists(home.resolve("servers/a")));
    }

    @Test
    void refusesDriveRoot() throws Exception {
        // Only inspected, so nothing of the real drive can be deleted.
        Path root = temporary.getRoot();
        ServerProfile profile = ServerProfile.create("Root", root.resolve("server.jar"));
        Server server = manager.add(profile);
        String key = assertThrows(UserException.class, () -> manager.inspectFiles(server)).key();
        assertTrue(List.of("error.delete.folder", "error.delete.nothing").contains(key), key);
    }

    @Test
    void refusesFolderOfTheGame() throws Exception {
        Path folder = createFiles("a");
        write(folder.resolve("options.txt"));
        assertRefused("error.delete.folder", add(folder));
    }

    @Test
    void doesNotFollowLinks() throws Exception {
        Path outside = temporary.resolve("outside");
        write(outside.resolve("level.dat"));
        Path folder = createFiles("a");
        link(folder.resolve("plugins"), outside);
        link(folder.resolve("world/region"), outside);
        link(folder.resolve("world_the_end"), outside);
        link(folder.resolve("whitelist.json"), outside.resolve("level.dat"));
        link(folder.resolve("crash-reports"), temporary.resolve("missing"));
        Server server = add(folder);
        manager.delete(server, manager.inspectFiles(server));
        assertFalse(Files.exists(folder));
        assertEquals(List.of("level.dat"), list(outside));
    }

    @Test
    void refusesLinkedServerFolder() throws Exception {
        Path folder = createFiles("real");
        link(temporary.resolve("alias"), folder);
        assertRefused("error.delete.link", add(temporary.resolve("alias")));
        assertTrue(Files.exists(folder.resolve("world/level.dat")));
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void doesNotFollowJunctions() throws Exception {
        Path outside = temporary.resolve("outside");
        write(outside.resolve("level.dat"));
        Path folder = createFiles("a");
        junction(folder.resolve("plugins"), outside);
        junction(folder.resolve("world/region"), outside);
        junction(temporary.resolve("alias"), outside);
        assertRefused("error.delete.link", add(temporary.resolve("alias")));
        Server server = add(folder);
        manager.delete(server, manager.inspectFiles(server));
        assertFalse(Files.exists(folder));
        assertEquals(List.of("level.dat"), list(outside));
    }

    @Test
    void reportsFilesThatCannotBeDeleted() throws Exception {
        Path folder = createFiles("a");
        Path stuck = folder.resolve("world/region/r.0.0.mca");
        write(stuck);
        Server server = add(folder);
        ServerFiles.Contents contents = manager.inspectFiles(server);
        try (AutoCloseable block = preventDeletion(stuck)) {
            assertNotNull(block);
            UserException error = assertThrows(UserException.class, () -> manager.delete(server, contents));
            assertEquals("error.delete.incomplete", error.key());
            assertArrayEquals(new Object[]{1, stuck}, error.arguments());
        }
        // Everything else is gone, but the server is still listed and recognized, so the user can try again.
        assertEquals(List.of("server.properties", "world"), list(folder));
        assertEquals(List.of(server.profile()), storage.loadServers());
        assertFalse(server.isBusy());
        manager.delete(server, manager.inspectFiles(server));
        assertFalse(Files.exists(folder));
        assertEquals(List.of(), storage.loadServers());
    }

    @Test
    void deletesNothingIfFilesChangedAfterConfirmation() throws Exception {
        Path folder = createFiles("a");
        Server server = add(folder);
        ServerFiles.Contents contents = manager.inspectFiles(server);
        write(folder.resolve("notes.txt"));
        assertKey("error.delete.changed", () -> manager.delete(server, contents));
        assertTrue(Files.exists(folder.resolve("world/level.dat")));
        assertFalse(server.isBusy());
    }

    @Test
    void keepsServerInListIfItCannotBeSaved() throws Exception {
        Server server = add(createFiles("a"));
        ServerFiles.Contents contents = manager.inspectFiles(server);
        Path data = home.resolve(".spawnkeeper");
        Files.delete(data.resolve("servers.json"));
        Files.delete(data);
        Files.createFile(data);
        assertThrows(IOException.class, () -> manager.delete(server, contents));
        assertEquals(List.of(server), manager.servers());
        assertFalse(server.isBusy());
    }

    private Path createFiles(String name) throws IOException {
        Path folder = temporary.resolve(name).normalize();
        for (String file : List.of(
                "server.jar", "server.properties", "eula.txt", "ops.json", "world/level.dat",
                "world_nether/DIM-1/region/r.0.0.mca", "backups/world.zip", "logs/latest.log"
        )) {
            write(folder.resolve(file));
        }
        return folder;
    }

    private Server add(Path folder) throws Exception {
        return manager.add(ServerProfile.create(folder.toString(), folder.resolve("server.jar")));
    }

    private static void write(Path file) throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, "");
    }

    private static List<String> list(Path folder) throws IOException {
        try (var files = Files.list(folder)) {
            return names(files.toList()).stream().sorted().toList();
        }
    }

    private static List<String> names(List<Path> files) {
        return files.stream().map(file -> file.getFileName().toString()).toList();
    }

    private static void link(Path link, Path target) throws IOException {
        try {
            Files.createSymbolicLink(link, target);
        } catch (FileSystemException e) {
            if (!System.getProperty("os.name").startsWith("Windows") || e instanceof FileAlreadyExistsException) {
                throw e;
            }
            abort("Windows only lets some users create links: " + e);
        }
    }

    private static void junction(Path link, Path target) throws Exception {
        Process process = new ProcessBuilder("cmd", "/c", "mklink", "/J", link.toString(), target.toString())
                .redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectErrorStream(true).start();
        assertEquals(0, process.waitFor());
        assertTrue(Files.exists(link, LinkOption.NOFOLLOW_LINKS));
    }

    private static AutoCloseable preventDeletion(Path file) throws IOException {
        if (System.getProperty("os.name").startsWith("Windows")) {
            // Unlike Files.newInputStream, this does not let others delete the open file.
            return new FileInputStream(file.toFile());
        }
        Path folder = file.getParent();
        var permissions = Files.getPosixFilePermissions(folder);
        Files.setPosixFilePermissions(folder, PosixFilePermissions.fromString("r-xr-xr-x"));
        AutoCloseable restore = () -> Files.setPosixFilePermissions(folder, permissions);
        if (Files.isWritable(folder)) {
            Files.setPosixFilePermissions(folder, permissions);
            assumeFalse(true, "The administrator can delete everything");
        }
        return restore;
    }

    private void assertRefused(String key, Server server) {
        assertKey(key, () -> manager.inspectFiles(server));
    }

    private static void assertKey(String key, Executable action) {
        assertEquals(key, assertThrows(UserException.class, action).key());
    }
}
