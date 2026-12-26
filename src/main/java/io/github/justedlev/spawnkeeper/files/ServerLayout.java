package io.github.justedlev.spawnkeeper.files;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

/**
 * Where a server keeps its files, relative to its folder.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class ServerLayout {

    static final String PROPERTIES = "server.properties";

    public static Path properties(Path serverDirectory) {
        return serverDirectory.resolve(PROPERTIES);
    }

    public static Path mods(Path serverDirectory) {
        return serverDirectory.resolve("mods");
    }

    /**
     * Returns the name of the main world, which the names of the other dimensions begin with.
     */
    static String worldName(Path serverDirectory) throws IOException {
        String name = PropertiesFile.read(properties(serverDirectory)).getOrDefault("level-name", "").trim();
        return name.isEmpty() ? "world" : name;
    }

    /**
     * Returns the names of the main world and the other dimensions, which can be separate directories.
     */
    static Set<String> worldNames(Path serverDirectory) throws IOException {
        String world = worldName(serverDirectory);
        return Set.of(world, world + "_nether", world + "_the_end");
    }

    /**
     * Whether something directly in the server's folder is a world, or a link in the place of one. Servers with plugins
     * can have more worlds than the ones named in {@code server.properties}.
     */
    static boolean isWorld(Path entry, Set<String> worldNames) throws IOException {
        return worldNames.contains(entry.getFileName().toString())
                || FileTree.isRealDirectory(entry) && Files.exists(entry.resolve("level.dat"));
    }
}
