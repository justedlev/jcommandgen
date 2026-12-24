package spawnkeeper.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import spawnkeeper.UserException;

import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.UUID;

/**
 * Everything needed to launch one server.
 *
 * @param javaPath path of the Java executable, or an empty string for the default one
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ServerProfile(String id, String name, String directory, String jarName,
                            int minRamMb, int maxRamMb, String javaPath,
                            boolean serverWindow, boolean skipOutdatedWarning, boolean autoRestart) {

    public static final int LOWEST_RAM_MB = 512;

    public ServerProfile {
        javaPath = javaPath == null ? "" : javaPath.trim();
    }

    public static ServerProfile create(String name, Path jar) {
        Path absolute = jar.toAbsolutePath().normalize();
        return new ServerProfile(UUID.randomUUID().toString(), name, absolute.getParent().toString(),
                absolute.getFileName().toString(), 1024, 2048, "", false, false, false);
    }

    public ServerProfile withPaths(String newDirectory, String newJavaPath) {
        return new ServerProfile(id, name, newDirectory, jarName, minRamMb, maxRamMb, newJavaPath,
                serverWindow, skipOutdatedWarning, autoRestart);
    }

    public Path directoryPath() {
        return Path.of(directory);
    }

    public Path jarPath() {
        return directoryPath().resolve(jarName);
    }

    public void validate() throws UserException {
        if (name == null || name.isBlank()) {
            throw new UserException("error.name.empty");
        }
        if (minRamMb < LOWEST_RAM_MB) {
            throw new UserException("error.ram.low", LOWEST_RAM_MB);
        }
        if (minRamMb > maxRamMb) {
            throw new UserException("error.ram.order");
        }
        if (!javaPath.isEmpty() && !isFile(javaPath)) {
            throw new UserException("error.java.missing", javaPath);
        }
    }

    private static boolean isFile(String path) {
        try {
            return Files.isRegularFile(Path.of(path));
        } catch (InvalidPathException e) {
            return false;
        }
    }

}
