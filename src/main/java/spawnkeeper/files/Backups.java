package spawnkeeper.files;

import spawnkeeper.UserException;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/** Zips and restores the world directories of a server. */
public final class Backups {

    public static final String DIRECTORY = "backups";
    private static final DateTimeFormatter TIMESTAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss");

    public record Backup(Path file, long size, Instant created) {
    }

    private Backups() {
    }

    /** Returns the existing backups, newest first. */
    public static List<Backup> list(Path serverDirectory) throws IOException {
        Path directory = serverDirectory.resolve(DIRECTORY);
        if (!Files.isDirectory(directory)) {
            return List.of();
        }
        List<Backup> backups = new ArrayList<>();
        try (Stream<Path> files = Files.list(directory)) {
            for (Path file : (Iterable<Path>) files.filter(path -> path.toString().endsWith(".zip"))::iterator) {
                backups.add(new Backup(file, Files.size(file), Files.getLastModifiedTime(file).toInstant()));
            }
        }
        backups.sort(Comparator.comparing(Backup::created).reversed());
        return backups;
    }

    public static Path create(Path serverDirectory) throws IOException, UserException {
        List<Path> worlds = existingWorlds(serverDirectory);
        if (worlds.isEmpty()) {
            throw new UserException("error.backup.no-world");
        }
        Path directory = Files.createDirectories(serverDirectory.resolve(DIRECTORY));
        Path target = unused(directory, "world-" + LocalDateTime.now().format(TIMESTAMP), ".zip");
        Path temporary = target.resolveSibling(target.getFileName() + ".tmp");
        try {
            try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(temporary))) {
                for (Path world : worlds) {
                    add(zip, serverDirectory, world);
                }
            }
            return Files.move(temporary, target);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    /**
     * Replaces the current world with a backup. The current world is moved to the backups directory,
     * so the operation can be undone by hand.
     */
    public static void restore(Path serverDirectory, Path backup) throws IOException, UserException {
        Path directory = serverDirectory.resolve(DIRECTORY);
        // Extract first, so a damaged archive leaves the current world untouched.
        Path extracted = Files.createTempDirectory(directory, "restore");
        List<Path[]> moved = new ArrayList<>();
        try {
            extract(backup, extracted);
            List<Path> restored;
            try (Stream<Path> files = Files.list(extracted)) {
                restored = files.toList();
            }
            if (restored.isEmpty()) {
                throw new UserException("error.backup.empty");
            }
            Path previous = Files.createDirectory(
                    unused(directory, "before-restore-" + LocalDateTime.now().format(TIMESTAMP), ""));
            List<Path> replaced = new ArrayList<>(existingWorlds(serverDirectory));
            for (Path world : restored) {
                Path current = serverDirectory.resolve(world.getFileName().toString());
                if (Files.exists(current) && !replaced.contains(current)) {
                    replaced.add(current);
                }
            }
            for (Path world : replaced) {
                move(world, previous.resolve(world.getFileName()), moved);
            }
            for (Path world : restored) {
                move(world, serverDirectory.resolve(world.getFileName().toString()), moved);
            }
        } catch (IOException e) {
            for (int i = moved.size() - 1; i >= 0; i--) {
                Files.move(moved.get(i)[1], moved.get(i)[0]);
            }
            throw e;
        } finally {
            deleteRecursively(extracted);
        }
    }

    private static void move(Path source, Path target, List<Path[]> moved) throws IOException {
        Files.move(source, target);
        moved.add(new Path[]{source, target});
    }

    private static List<Path> existingWorlds(Path serverDirectory) throws IOException, UserException {
        String name = PropertiesFile.read(serverDirectory.resolve("server.properties"))
                .getOrDefault("level-name", "world").trim();
        if (name.isEmpty()) {
            name = "world";
        }
        Path world;
        try {
            world = serverDirectory.resolve(name).normalize();
        } catch (InvalidPathException e) {
            throw new UserException("error.backup.level-name", name);
        }
        // Worlds elsewhere, or nested in other directories, are not supported.
        if (!serverDirectory.normalize().equals(world.getParent()) || world.endsWith(DIRECTORY)) {
            throw new UserException("error.backup.level-name", name);
        }
        // Bukkit-based servers keep the other dimensions in separate directories.
        return Stream.of("", "_nether", "_the_end")
                .map(suffix -> world.resolveSibling(world.getFileName() + suffix))
                .filter(Files::isDirectory)
                .toList();
    }

    private static Path unused(Path directory, String name, String extension) {
        Path candidate = directory.resolve(name + extension);
        for (int i = 2; Files.exists(candidate); i++) {
            candidate = directory.resolve(name + "-" + i + extension);
        }
        return candidate;
    }

    private static void add(ZipOutputStream zip, Path root, Path world) throws IOException {
        Files.walkFileTree(world, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attributes) throws IOException {
                zip.putNextEntry(new ZipEntry(entryName(root, dir) + "/"));
                zip.closeEntry();
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
                // The running server holds an exclusive lock on session.lock and recreates it on start.
                if (attributes.isRegularFile() && !file.endsWith("session.lock")) {
                    zip.putNextEntry(new ZipEntry(entryName(root, file)));
                    Files.copy(file, zip);
                    zip.closeEntry();
                }
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private static String entryName(Path root, Path path) {
        return root.relativize(path).toString().replace('\\', '/');
    }

    private static void extract(Path archive, Path target) throws IOException {
        try (InputStream input = Files.newInputStream(archive); ZipInputStream zip = new ZipInputStream(input)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                Path path = target.resolve(entry.getName()).normalize();
                if (!path.startsWith(target)) {
                    throw new IOException("Unsafe path in archive: " + entry.getName());
                }
                if (entry.isDirectory()) {
                    Files.createDirectories(path);
                } else {
                    Files.createDirectories(path.getParent());
                    try (OutputStream output = Files.newOutputStream(path)) {
                        zip.transferTo(output);
                    }
                }
            }
        }
    }

    private static void deleteRecursively(Path directory) throws IOException {
        try (Stream<Path> files = Files.walk(directory)) {
            for (Path path : (Iterable<Path>) files.sorted(Comparator.reverseOrder())::iterator) {
                Files.deleteIfExists(path);
            }
        }
    }

}
