package io.github.justedlev.spawnkeeper.files;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;

/**
 * The {@code eula.txt} file, without which a Minecraft server refuses to start.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class Eula {

    public static final String URL = "https://aka.ms/MinecraftEULA";
    private static final String KEY = "eula";

    public static boolean isAccepted(Path serverDirectory) throws IOException {
        return Boolean.parseBoolean(PropertiesFile.read(file(serverDirectory)).getOrDefault(KEY, "").trim());
    }

    public static void setAccepted(Path serverDirectory, boolean accepted) throws IOException {
        PropertiesFile.update(file(serverDirectory), Map.of(KEY, Boolean.toString(accepted)));
    }

    private static Path file(Path serverDirectory) {
        return serverDirectory.resolve("eula.txt");
    }
}
