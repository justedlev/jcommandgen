package io.github.justedlev.spawnkeeper.server;

import io.github.justedlev.spawnkeeper.files.PropertiesFile;
import io.github.justedlev.spawnkeeper.files.ServerLayout;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Keeps servers that run at the same time on different ports.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class ServerPorts {

    /**
     * The running server that already uses a port.
     */
    public record Conflict(Server server, int port) {
    }

    /**
     * Finds a running server that uses the port with which the given server would start now.
     */
    public static Optional<Conflict> findConflict(Server server, List<Server> all) {
        ServerAddress address = ServerAddress.of(server.profile().directoryPath());
        return all.stream()
                .filter(other -> other != server)
                .filter(other -> other.process().address().filter(address::conflictsWith).isPresent())
                .findFirst()
                .map(other -> new Conflict(other, address.port()));
    }

    /**
     * Gives a new server the first port, from the default one up, that no other server uses.
     */
    public static void assignFree(Server server, List<Server> all) throws IOException {
        Set<Integer> used = new HashSet<>();
        for (Server other : all) {
            if (other != server) {
                used.add(ServerAddress.of(other.profile().directoryPath()).port());
                other.process().address().ifPresent(address -> used.add(address.port()));
            }
        }
        int port = ServerAddress.DEFAULT_PORT;
        while (used.contains(port) && port < ServerAddress.HIGHEST_PORT) {
            port++;
        }
        PropertiesFile.update(
                ServerLayout.properties(server.profile().directoryPath()),
                Map.of("server-port", String.valueOf(port))
        );
    }
}
