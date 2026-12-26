package io.github.justedlev.spawnkeeper.server;

import io.github.justedlev.spawnkeeper.Configuration;
import io.github.justedlev.spawnkeeper.files.AppStorage;
import io.github.justedlev.spawnkeeper.files.Eula;
import io.github.justedlev.spawnkeeper.files.PropertiesFile;
import io.github.justedlev.spawnkeeper.model.ServerProfile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Timeout(30)
class ServerPortsTest {

    @TempDir
    Path directory;

    private ServerManager manager;

    @BeforeEach
    void setUp() throws Exception {
        manager = new ServerManager(AppStorage.inHome(directory.resolve("home")), Configuration.defaults());
    }

    @AfterEach
    void tearDown() throws Exception {
        manager.killAll();
        while (manager.hasActiveServers()) {
            Thread.sleep(20);
        }
    }

    private Server add(String name, String properties) throws Exception {
        Path folder = Files.createDirectory(directory.resolve(name));
        Eula.setAccepted(folder, true);
        if (properties != null) {
            write(folder, properties);
        }
        return manager.add(ServerProfile.create(name, FakeServer.createJar(folder)));
    }

    private static void write(Path folder, String properties) throws Exception {
        Files.writeString(folder.resolve("server.properties"), properties);
    }

    private static Map<String, String> properties(Server server) throws Exception {
        return PropertiesFile.read(server.profile().directoryPath().resolve("server.properties"));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {"", "motd=Hi", "server-port=", "server-port=abc", "server-port=99999999999",
                    "server-port=\\u00"}
    )
    void missingOrUnreadablePortIsTheDefault(String properties) throws Exception {
        write(directory, properties);
        assertEquals(new ServerAddress("", 25565), ServerAddress.of(directory));
    }

    @Test
    void readsAddress() throws Exception {
        assertEquals(new ServerAddress("", 25565), ServerAddress.of(directory.resolve("missing")));
        write(directory, "server-ip=127.0.0.1\nserver-port=25570\n");
        assertEquals(new ServerAddress("127.0.0.1", 25570), ServerAddress.of(directory));
    }

    @ParameterizedTest
    @CsvSource(
            {
                    "'', 1000, '', 1000, true",
                    "'', 1000, '', 1001, false",
                    "'', 0, '', 0, false",
                    "'', 1000, 127.0.0.1, 1000, true",
                    "0.0.0.0, 1000, 127.0.0.1, 1000, true",
                    "::, 1000, 127.0.0.1, 1000, true",
                    "127.0.0.1, 1000, 127.0.0.1, 1000, true",
                    "127.0.0.1, 1000, 127.0.0.2, 1000, false",
                    "127.0.0.1, 1000, localhost, 1000, true",
                    "::1, 1000, 0:0:0:0:0:0:0:1, 1000, true",
                    "mc.invalid, 1000, MC.invalid, 1000, true",
                    "mc.invalid, 1000, 127.0.0.1, 1000, false",
                    "999.0.0.1, 1000, 127.0.0.1, 1000, false",
                    ":bad:, 1000, 127.0.0.1, 1000, false"}
    )
    void comparesAddresses(String firstIp, int firstPort, String secondIp, int secondPort, boolean conflict) {
        ServerAddress first = new ServerAddress(firstIp, firstPort);
        ServerAddress second = new ServerAddress(secondIp, secondPort);
        assertEquals(conflict, first.conflictsWith(second));
        assertEquals(conflict, second.conflictsWith(first));
    }

    @Test
    void findsOnlyRunningServersWithThePortTheyWereStartedWith() throws Exception {
        Server running = add("running", "server-port=25565");
        Server next = add("next", null);
        assertTrue(ServerPorts.findConflict(next, manager.servers()).isEmpty());

        running.start();
        assertEquals(
                new ServerPorts.Conflict(running, 25565),
                ServerPorts.findConflict(next, manager.servers()).orElseThrow()
        );
        assertTrue(ServerPorts.findConflict(running, manager.servers()).isEmpty());

        write(running.profile().directoryPath(), "server-port=25570");
        assertTrue(ServerPorts.findConflict(next, manager.servers()).isPresent());
        write(next.profile().directoryPath(), "server-port=25570");
        assertTrue(ServerPorts.findConflict(next, manager.servers()).isEmpty());

        write(next.profile().directoryPath(), "server-port=25565");
        running.process().kill();
        while (running.process().state().isActive()) {
            Thread.sleep(20);
        }
        assertTrue(ServerPorts.findConflict(next, manager.servers()).isEmpty());
    }

    @Test
    void restartUsesTheNewPort() throws Exception {
        Server first = add("first", "server-port=25565");
        Server second = add("second", "server-port=25566");
        first.start();
        second.start();
        write(second.profile().directoryPath(), "server-port=25565");
        assertEquals(first, ServerPorts.findConflict(second, manager.servers()).orElseThrow().server());

        write(first.profile().directoryPath(), "server-port=25567");
        first.restart();
        while (first.process().address().filter(address -> address.port() == 25567).isEmpty()) {
            Thread.sleep(20);
        }
        assertTrue(ServerPorts.findConflict(second, manager.servers()).isEmpty());
    }

    @Test
    void newServersGetTheNextFreePort() throws Exception {
        Server first = add("first", null);
        ServerPorts.assignFree(first, manager.servers());
        assertEquals(Map.of("server-port", "25565"), properties(first));

        add("gap", "server-port=25567");
        // This one has no file yet, so it would start with the default port.
        add("unknown", null);
        Server running = add("running", "server-port=25566");
        running.start();
        // It still uses the previous port until it restarts.
        write(running.profile().directoryPath(), "server-port=25568");

        Server created = add("created", "motd=Hi");
        ServerPorts.assignFree(created, manager.servers());
        assertEquals(Map.of("motd", "Hi", "server-port", "25569"), properties(created));
        assertEquals("25568", properties(running).get("server-port"));
    }
}
