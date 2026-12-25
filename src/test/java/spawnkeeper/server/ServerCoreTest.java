package spawnkeeper.server;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import spawnkeeper.UserException;
import spawnkeeper.files.AppStorage;
import spawnkeeper.files.Eula;
import spawnkeeper.model.ServerProfile;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ServerCoreTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "[12:00:00] [Server thread/INFO]: Steve joined the game",
            "[12:00:00 INFO]: Steve joined the game",
            "[24Dec2026 12:00:00.000] [Server thread/INFO] [net.minecraft.server.MinecraftServer/]: Steve joined the game"})
    void recognizesJoins(String line) {
        assertEquals("Steve", LogEvents.playerChange(line).orElseThrow().name());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "[12:00:00] [Server thread/INFO]: Steve (formerly known as Alex) joined the game",
            "[12:00:00 INFO]: Steve (formerly known as Alex) joined the game"})
    void listsRenamedPlayersUnderTheNewName(String line) {
        assertEquals(new LogEvents.PlayerChange("Steve", true), LogEvents.playerChange(line).orElseThrow());
    }

    @Test
    void recognizesLeavingPlayers() {
        assertEquals(new LogEvents.PlayerChange("Steve", false),
                LogEvents.playerChange("[12:00:00] [Server thread/INFO]: Steve left the game").orElseThrow());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "[12:00:00] [Server thread/INFO]: <Steve> Bob joined the game",
            "[12:00:00] [Server thread/INFO]: <Steve> ]: Bob joined the game",
            "[12:00:00] [Server thread/INFO]: [Steve] Bob joined the game",
            "[12:00:00] [Server thread/INFO]: * Steve joined the game",
            "[12:00:00] [Server thread/INFO]: <Steve> Bob (formerly known as Rob) joined the game",
            "[12:00:00] [Server thread/INFO]: <Steve> ]: Bob (formerly known as Rob) joined the game",
            "[12:00:00] [Server thread/INFO]: [Steve] Bob (formerly known as Rob) joined the game",
            "[12:00:00] [Server thread/INFO]: * Steve (formerly known as Rob) joined the game",
            "[12:00:00] [Server thread/INFO]: Steve (formerly known as <Rob> hi) joined the game"})
    void ignoresImitatedJoins(String line) {
        assertTrue(LogEvents.playerChange(line).isEmpty());
    }

    @Test
    void removesTerminalColors() {
        assertEquals("[12:00:00 INFO]: Hi", LogEvents.clean("\u001B[38;5;2m[12:00:00 INFO]: Hi\u001B[m"));
    }

    @Test
    void consoleKeepsNewestLines() {
        ConsoleLog log = new ConsoleLog();
        for (int i = 0; i < ConsoleLog.CAPACITY + 10; i++) {
            log.add("line " + i);
        }
        ConsoleLog.Chunk all = log.readSince(0);
        assertEquals(ConsoleLog.CAPACITY, all.lines().size());
        assertEquals("line 10", all.lines().get(0));
        log.add("last");
        assertEquals(List.of("last"), log.readSince(all.position()).lines());
    }

    @Test
    void savesServersAndRejectsSharedDirectory(@TempDir Path directory) throws Exception {
        AppStorage storage = AppStorage.inHome(directory);
        ServerManager manager = new ServerManager(storage);
        Server first = manager.add(ServerProfile.create("Выживание", directory.resolve("a/server.jar")));
        manager.add(ServerProfile.create("Second", directory.resolve("b/server.jar")));
        assertThrows(UserException.class,
                () -> manager.add(ServerProfile.create("Copy", directory.resolve("a/other.jar"))));

        assertEquals(manager.servers().stream().map(Server::profile).toList(), storage.loadServers());
        manager.remove(first);
        assertEquals(1, new ServerManager(storage).servers().size());
    }

    @Test
    void loadsServersSavedWithoutArguments(@TempDir Path directory) throws Exception {
        Path file = Files.createDirectories(directory.resolve(".spawnkeeper")).resolve("servers.json");
        Files.writeString(file, """
                [ {
                  "id" : "1", "name" : "Old", "directory" : "dir", "jarName" : "a.jar",
                  "minRamMb" : 1024, "maxRamMb" : 2048, "javaPath" : "",
                  "serverWindow" : false, "skipOutdatedWarning" : true, "autoRestart" : true
                } ]
                """);
        assertEquals(List.of(new ServerProfile("1", "Old", "dir", "a.jar", 1024, 2048, "", "", "",
                false, true, true)), AppStorage.inHome(directory).loadServers());
    }

    @Test
    void keepsArgumentsWhenPathsChangeAndAfterSaving(@TempDir Path directory) throws Exception {
        AppStorage storage = AppStorage.portable(directory);
        ServerProfile profile = withArguments("-Da=\"b c\"", "--port 1");
        storage.saveServers(List.of(profile));
        ServerProfile loaded = storage.loadServers().get(0);
        assertEquals("-Da=\"b c\"", loaded.javaArguments());
        assertEquals("--port 1", loaded.serverArguments());
    }

    @Test
    void placesArgumentsAroundTheJar() throws Exception {
        List<String> command = LaunchCommand.of(withArguments("-XX:+UseZGC \"-Da=b c\"", "--port 25566"));
        int jar = command.indexOf("-jar");
        assertEquals(List.of("-XX:+UseZGC", "-Da=b c", "-jar", "a.jar", "nogui", "--port", "25566"),
                command.subList(jar - 2, command.size()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"-Xmx4G", "-Xms1G", "-mx4G", "-ms1G", "\"-Xmx4G\"", "-XX:+UseZGC -XX:MaxHeapSize=4g",
            "-XX:InitialHeapSize=1g"})
    void rejectsMemoryInJavaArguments(String arguments) {
        assertEquals("error.arguments.memory",
                assertThrows(UserException.class, withArguments(arguments, "")::validate).key());
    }

    @Test
    void validatesArguments() throws Exception {
        withArguments("-Xmn512M -Xss1M", "-Xmx4G").validate();
        assertEquals("error.arguments.quote",
                assertThrows(UserException.class, withArguments("\"-Da", "")::validate).key());
        assertEquals("error.arguments.quote",
                assertThrows(UserException.class, withArguments("", "\"--a")::validate).key());
    }

    private static ServerProfile withArguments(String java, String server) {
        return new ServerProfile("id", "A", "dir", "a.jar", 1024, 2048, "", java, server, false, false, false);
    }

    @Test
    void portableServersMoveWithTheFolder(@TempDir Path directory) throws Exception {
        Path root = directory.resolve("old");
        Path java = Files.createFile(Files.createDirectories(root.resolve("jdk/bin")).resolve("java"));
        Path outside = directory.resolve("outside/server.jar");
        AppStorage storage = AppStorage.portable(root);
        storage.checkWritable();
        ServerManager manager = new ServerManager(storage);
        ServerProfile inside = ServerProfile.create("Inside", storage.serversDirectory().resolve("a/server.jar"));
        manager.add(inside.withPaths(inside.directory(), java.toString()));
        manager.add(ServerProfile.create("Outside", outside));
        assertEquals(manager.servers().stream().map(Server::profile).toList(), storage.loadServers());

        Path moved = Files.move(root, directory.resolve("new"));
        List<ServerProfile> servers = AppStorage.portable(moved).loadServers();
        assertEquals(moved.resolve("servers/a"), servers.get(0).directoryPath());
        assertEquals(moved.resolve("jdk/bin/java").toString(), servers.get(0).javaPath());
        assertEquals(outside.getParent(), servers.get(1).directoryPath());
        assertEquals("", servers.get(1).javaPath());
    }

    @Test
    void portableVersionReportsFolderWithoutAccess(@TempDir Path directory) throws Exception {
        // A file in place of the folder fails on every system, also for administrators.
        AppStorage storage = AppStorage.portable(Files.createFile(directory.resolve("file")));
        assertEquals("error.portable.read-only",
                assertThrows(UserException.class, storage::checkWritable).key());
    }

    @Test
    void keepsServerWhoseWorldIsInUse(@TempDir Path directory) throws Exception {
        ServerManager manager = new ServerManager(AppStorage.inHome(directory.resolve("home")));
        Server server = manager.add(ServerProfile.create("A", directory.resolve("a/server.jar")));
        assertFalse(manager.hasUnfinishedWork());
        server.process().reserve(true);
        assertTrue(manager.hasUnfinishedWork());
        assertEquals("error.server.busy", assertThrows(UserException.class, () -> manager.remove(server)).key());
        assertEquals(List.of(server), manager.servers());

        server.process().release();
        manager.remove(server);
        // A backup that was requested just before the removal must not begin afterwards.
        assertThrows(UserException.class, () -> WorldBackup.create(server));
        assertFalse(manager.hasUnfinishedWork());
    }

    @Test
    void stopsServerOnlyAfterItsBackup(@TempDir Path directory) throws Exception {
        ServerManager manager = new ServerManager(AppStorage.inHome(directory.resolve("home")));
        Eula.setAccepted(directory, true);
        Server server = manager.add(ServerProfile.create("A", FakeServer.createJar(directory)));
        server.start();
        try {
            server.process().reserve(false);
            manager.stopIdle();
            assertNotEquals(ServerState.STOPPING, server.process().state());
            server.process().release();
            manager.stopIdle();
            assertEquals(ServerState.STOPPING, server.process().state());
        } finally {
            server.process().kill();
            while (server.process().state().isActive()) {
                Thread.sleep(20);
            }
        }
    }

    @Test
    void validatesProfile() {
        assertInvalid("error.name.empty", " ", 1024, 2048, "");
        assertInvalid("error.ram.low", "A", 100, 2048, "");
        assertInvalid("error.ram.order", "A", 4096, 2048, "");
        assertInvalid("error.java.missing", "A", 1024, 2048, "/no/such/java");
    }

    private static void assertInvalid(String key, String name, int min, int max, String java) {
        ServerProfile profile = new ServerProfile("id", name, "dir", "a.jar", min, max, java, "", "",
                false, false, false);
        assertEquals(key, assertThrows(UserException.class, profile::validate).key());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Caused by: java.lang.UnsupportedClassVersionError: net/minecraft/server/Main has been compiled by a more "
                    + "recent version of the Java Runtime",
            "Minecraft 26.1 and newer requires running the server with Java 25 or above. For information on how to "
                    + "update Java, see https://docs.papermc.io/misc/java-install",
            "\t - Mod 'Minecraft' (minecraft) 1.21.11 requires version 21 or later of 'OpenJDK 64-Bit Server VM' "
                    + "(java), but only the wrong version is present: 17!"})
    void recognizesOldJava(String line) {
        assertTrue(LogEvents.needsNewerJava(line));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "[12:00:00 INFO]: <Steve> Minecraft 26.1 requires running the server with Java 25 or above.",
            "[12:00:00] [Server thread/INFO]: <Steve>  - Mod 'Minecraft' (minecraft) 1 requires 2 of 'Java' (java), 3",
            "\t- minecraft 1.21.11"})
    void ignoresOtherMentionsOfJava(String line) {
        assertFalse(LogEvents.needsNewerJava(line));
    }

}
