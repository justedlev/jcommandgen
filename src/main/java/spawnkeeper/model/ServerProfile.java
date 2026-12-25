package spawnkeeper.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import spawnkeeper.UserException;

import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

/**
 * Everything needed to launch one server.
 *
 * @param javaPath        path of the Java executable, or an empty string for the default one
 * @param javaArguments   additional arguments for Java, as typed by the user; see {@link Arguments}
 * @param serverArguments additional arguments for the server, in the same form
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ServerProfile(String id, String name, String directory, String jarName,
                            int minRamMb, int maxRamMb, String javaPath,
                            String javaArguments, String serverArguments,
                            boolean serverWindow, boolean skipOutdatedWarning, boolean autoRestart) {

    public static final int LOWEST_RAM_MB = 512;
    /** Java options that set the same memory limits as {@link #minRamMb} and {@link #maxRamMb}. */
    private static final List<String> MEMORY_OPTIONS =
            List.of("-Xms", "-Xmx", "-ms", "-mx", "-XX:InitialHeapSize=", "-XX:MaxHeapSize=");

    public ServerProfile {
        javaPath = javaPath == null ? "" : javaPath.trim();
        // Files from versions without custom arguments do not contain them.
        javaArguments = javaArguments == null ? "" : javaArguments.trim();
        serverArguments = serverArguments == null ? "" : serverArguments.trim();
    }

    public static ServerProfile create(String name, Path jar) {
        Path absolute = jar.toAbsolutePath().normalize();
        return new ServerProfile(UUID.randomUUID().toString(), name, absolute.getParent().toString(),
                absolute.getFileName().toString(), 1024, 2048, "", "", "", false, false, false);
    }

    public ServerProfile withPaths(String newDirectory, String newJavaPath) {
        return new ServerProfile(id, name, newDirectory, jarName, minRamMb, maxRamMb, newJavaPath,
                javaArguments, serverArguments, serverWindow, skipOutdatedWarning, autoRestart);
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
        for (String argument : Arguments.split(javaArguments)) {
            // Java would silently use the last value, so the memory shown in the settings would be wrong.
            if (MEMORY_OPTIONS.stream().anyMatch(argument::startsWith)) {
                throw new UserException("error.arguments.memory", argument);
            }
        }
        Arguments.split(serverArguments);
    }

    private static boolean isFile(String path) {
        try {
            return Files.isRegularFile(Path.of(path));
        } catch (InvalidPathException e) {
            return false;
        }
    }

}
