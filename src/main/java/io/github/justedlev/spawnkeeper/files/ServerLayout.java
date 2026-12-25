package io.github.justedlev.spawnkeeper.files;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.io.IOException;
import java.nio.file.Path;

/** Where a server keeps its files, relative to its folder. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class ServerLayout {

    static final String PROPERTIES = "server.properties";

    public static Path properties(Path serverDirectory) {
        return serverDirectory.resolve(PROPERTIES);
    }

    public static Path mods(Path serverDirectory) {
        return serverDirectory.resolve("mods");
    }

    /** Returns the name of the main world, which the names of the other dimensions begin with. */
    static String worldName(Path serverDirectory) throws IOException {
        String name = PropertiesFile.read(properties(serverDirectory)).getOrDefault("level-name", "").trim();
        return name.isEmpty() ? "world" : name;
    }

}
