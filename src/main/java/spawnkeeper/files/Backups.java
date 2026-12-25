package spawnkeeper.files;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import spawnkeeper.UserException;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.FileSystemLoopException;
import java.nio.file.FileVisitOption;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Zips and restores the world directories of a server.
 *
 * <p>A backup follows links, so it contains the files that the server sees. A restore never does: it moves links like
 * any other file and does not touch what they lead to. Measuring and deleting do not follow links either.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class Backups {

    public static final String DIRECTORY = "backups";
    /** Bukkit-based servers keep the other dimensions in separate directories. */
    private static final List<String> DIMENSION_SUFFIXES = List.of("", "_nether", "_the_end");
    private static final DateTimeFormatter TIMESTAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss");

    private static final String MANUAL_PREFIX = "world-";
    /** The mark of automatic backups. Old ones are deleted without asking, so nothing else may get such a name. */
    private static final String AUTOMATIC_PREFIX = "auto-";
    private static final Pattern AUTOMATIC =
            Pattern.compile(AUTOMATIC_PREFIX + "(\\d{4}-\\d\\d-\\d\\d_\\d\\d-\\d\\d-\\d\\d)(?:-(\\d{1,6}))?\\.zip");
    private static final String REPLACED_PREFIX = "before-restore-";
    private static final Pattern REPLACED_WORLD =
            Pattern.compile(REPLACED_PREFIX + "\\d{4}-\\d\\d-\\d\\d_\\d\\d-\\d\\d-\\d\\d(-\\d+)?");
    private static final String EXTRACTED_PREFIX = ".spawnkeeper-restore-";
    private static final Pattern UNFINISHED_BACKUP =
            Pattern.compile("(world|auto)-\\d{4}-\\d\\d-\\d\\d_\\d\\d-\\d\\d-\\d\\d(-\\d+)?\\.zip\\.tmp");

    public enum Kind {
        /** A zip file that can be restored. */
        ARCHIVE,
        /** A zip file that the schedule created. It can be restored too. */
        AUTOMATIC,
        /** A directory with the world that a restore replaced. */
        REPLACED_WORLD
    }

    /** @param size the bytes that the backup itself uses, without files that links lead to */
    public record Backup(Path file, Kind kind, long size, Instant created) {
    }

    /** When an automatic backup was made, according to its name. Copying a file can change its other times. */
    private record AutomaticBackup(Path file, LocalDateTime time, int number) {
    }

    /** Returns the existing backups, newest first. This can be slow, because it measures the replaced worlds. */
    public static List<Backup> list(Path serverDirectory) throws IOException {
        Path directory = serverDirectory.resolve(DIRECTORY);
        if (!Files.isDirectory(directory)) {
            return List.of();
        }
        List<Backup> backups = new ArrayList<>();
        for (Path file : children(directory)) {
            try {
                BasicFileAttributes attributes = attributes(file);
                Kind kind = kind(file, attributes);
                if (kind != null) {
                    long size = kind == Kind.REPLACED_WORLD ? size(file) : attributes.size();
                    backups.add(new Backup(file, kind, size, attributes.lastModifiedTime().toInstant()));
                }
            } catch (NoSuchFileException e) {
                // It was deleted after the directory was read.
            }
        }
        backups.sort(Comparator.comparing(Backup::created).reversed());
        return backups;
    }

    /**
     * Deletes a backup permanently. Links in it are deleted themselves, but not what they lead to. Deletes as much as
     * possible, and fails if something is left.
     */
    public static void delete(Path serverDirectory, Path backup) throws IOException, UserException {
        Kind kind;
        try {
            kind = serverDirectory.resolve(DIRECTORY).equals(backup.getParent())
                    ? kind(backup, attributes(backup)) : null;
        } catch (NoSuchFileException e) {
            // Something else has deleted it, which is just as good.
            return;
        }
        if (kind == null) {
            throw new UserException("error.backup.unknown", backup);
        }
        if (kind == Kind.REPLACED_WORLD && containsCurrentWorld(serverDirectory, backup)) {
            throw new UserException("error.backup.in-use", backup);
        }
        List<Path> failed = new ArrayList<>();
        delete(backup, failed);
        if (!failed.isEmpty()) {
            throw new UserException("error.backup.delete", failed.size(), failed.get(0));
        }
    }

    /** Backs up the world. Fails rather than leaving out something because a link cannot be followed. */
    public static Path create(Path serverDirectory) throws IOException, UserException {
        return create(serverDirectory, MANUAL_PREFIX, LocalDateTime.now());
    }

    /** Backs up the world like {@link #create}, but marks the backup as one that may be deleted automatically. */
    public static Path createAutomatic(Path serverDirectory, LocalDateTime time) throws IOException, UserException {
        return create(serverDirectory, AUTOMATIC_PREFIX, time);
    }

    /** Returns when the last automatic backup was made, or null if there is none. Ignores times in the future. */
    public static Instant lastAutomatic(Path serverDirectory, Clock clock) throws IOException {
        Instant now = clock.instant();
        return automatic(serverDirectory).stream()
                .map(backup -> backup.time().atZone(clock.getZone()).toInstant())
                .filter(time -> !time.isAfter(now))
                .max(Comparator.naturalOrder()).orElse(null);
    }

    /**
     * Deletes the oldest automatic backups, and never anything else.
     *
     * @param created the backup that was just made, which always stays
     * @param keep    how many to keep, including the new one
     */
    public static void deleteOldAutomatic(Path serverDirectory, Path created, int keep)
            throws IOException, UserException {
        List<Path> old = automatic(serverDirectory).stream()
                .filter(backup -> !backup.file().equals(created))
                .sorted(Comparator.comparing(AutomaticBackup::time).thenComparing(AutomaticBackup::number).reversed())
                .skip(Math.max(0, keep - 1))
                .map(AutomaticBackup::file).toList();
        UserException problem = null;
        for (Path file : old) {
            try {
                delete(serverDirectory, file);
            } catch (UserException e) {
                problem = problem == null ? e : problem;
            }
        }
        if (problem != null) {
            throw problem;
        }
    }

    private static List<AutomaticBackup> automatic(Path serverDirectory) throws IOException {
        Path directory = serverDirectory.resolve(DIRECTORY);
        if (!Files.isDirectory(directory)) {
            return List.of();
        }
        return children(directory).stream()
                .filter(file -> Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS))
                .map(Backups::parseAutomatic).filter(Objects::nonNull).toList();
    }

    /** Returns null if the name is not exactly one that the schedule gives. */
    private static AutomaticBackup parseAutomatic(Path file) {
        Matcher matcher = AUTOMATIC.matcher(file.getFileName().toString());
        if (!matcher.matches()) {
            return null;
        }
        try {
            return new AutomaticBackup(file, LocalDateTime.parse(matcher.group(1), TIMESTAMP),
                    matcher.group(2) == null ? 1 : Integer.parseInt(matcher.group(2)));
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static Path create(Path serverDirectory, String prefix, LocalDateTime time)
            throws IOException, UserException {
        List<Path> worlds = existingWorlds(serverDirectory);
        if (worlds.isEmpty()) {
            throw new UserException("error.backup.no-world");
        }
        Path directory = Files.createDirectories(serverDirectory.resolve(DIRECTORY));
        deleteLeftovers(directory);
        // Check first, so that a link to a large folder around the world does not fill the disk before it is noticed.
        for (Path world : worlds) {
            checkLinks(world, directory);
        }
        Path target = unused(directory, prefix + time.format(TIMESTAMP), ".zip");
        Path temporary = target.resolveSibling(target.getFileName() + ".tmp");
        try {
            try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(temporary))) {
                int files = 0;
                for (Path world : worlds) {
                    files += add(zip, serverDirectory, world);
                }
                if (files == 0) {
                    throw new UserException("error.backup.no-world");
                }
            }
            return Files.move(temporary, target);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    /**
     * Replaces the current world with a backup. The current world is moved to the backups directory,
     * so the operation can be undone by hand. If it is a link, only the link is moved: the files it leads to stay
     * where they are, and the restored world becomes a normal directory of the server.
     */
    public static void restore(Path serverDirectory, Path backup) throws IOException, UserException {
        Path directory = serverDirectory.resolve(DIRECTORY);
        deleteLeftovers(directory);
        // Extract first, so a damaged archive leaves the current world untouched.
        Path extracted = Files.createTempDirectory(directory, EXTRACTED_PREFIX);
        List<Path[]> moved = new ArrayList<>();
        try {
            extract(backup, extracted);
            List<Path> restored;
            try (Stream<Path> files = Files.list(extracted)) {
                restored = files.toList();
            }
            if (!containsFile(extracted)) {
                throw new UserException("error.backup.empty");
            }
            Path previous = Files.createDirectory(
                    unused(directory, REPLACED_PREFIX + LocalDateTime.now().format(TIMESTAMP), ""));
            List<Path> replaced = new ArrayList<>(existingWorlds(serverDirectory));
            for (Path world : restored) {
                Path current = serverDirectory.resolve(world.getFileName().toString());
                if (Files.exists(current, LinkOption.NOFOLLOW_LINKS) && !replaced.contains(current)) {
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

    /** Returns the world directories, including links to them and broken links in their place. */
    private static List<Path> existingWorlds(Path serverDirectory) throws IOException, UserException {
        String name = levelName(serverDirectory);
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
        return DIMENSION_SUFFIXES.stream()
                .map(suffix -> world.resolveSibling(world.getFileName() + suffix))
                .filter(path -> Files.isDirectory(path) || isBrokenLink(path))
                .toList();
    }

    private static String levelName(Path serverDirectory) throws IOException {
        String name = PropertiesFile.read(serverDirectory.resolve("server.properties"))
                .getOrDefault("level-name", "").trim();
        return name.isEmpty() ? "world" : name;
    }

    /** Whether the server uses a world in this directory, through a link or through its {@code level-name}. */
    private static boolean containsCurrentWorld(Path serverDirectory, Path directory) throws IOException {
        Path real = directory.toRealPath();
        String name = levelName(serverDirectory);
        for (String suffix : DIMENSION_SUFFIXES) {
            try {
                if (serverDirectory.resolve(name + suffix).toRealPath().startsWith(real)) {
                    return true;
                }
            } catch (NoSuchFileException | InvalidPathException e) {
                // There is no such world.
            }
        }
        return false;
    }

    /** Returns what kind of backup this is, or null if it is something else. */
    private static Kind kind(Path file, BasicFileAttributes attributes) {
        String name = file.getFileName().toString();
        if (name.endsWith(".zip") && (attributes.isRegularFile() || attributes.isSymbolicLink())) {
            return attributes.isRegularFile() && parseAutomatic(file) != null ? Kind.AUTOMATIC : Kind.ARCHIVE;
        }
        return REPLACED_WORLD.matcher(name).matches() && isRealDirectory(attributes) ? Kind.REPLACED_WORLD : null;
    }

    private static BasicFileAttributes attributes(Path path) throws IOException {
        return Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
    }

    /** Whether this is a directory and not a link to one. Java reports Windows junctions as "other" directories. */
    private static boolean isRealDirectory(BasicFileAttributes attributes) {
        return attributes.isDirectory() && !attributes.isOther();
    }

    /** Measures a directory without following links. Leaves out what cannot be read. */
    private static long size(Path directory) throws IOException {
        long[] size = new long[1];
        Files.walkFileTree(directory, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attributes) {
                return isRealDirectory(attributes) ? FileVisitResult.CONTINUE : FileVisitResult.SKIP_SUBTREE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
                size[0] += attributes.size();
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFileFailed(Path file, IOException e) {
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path dir, IOException e) {
                return FileVisitResult.CONTINUE;
            }
        });
        return size[0];
    }

    private static List<Path> children(Path directory) throws IOException {
        try (Stream<Path> files = Files.list(directory)) {
            return files.toList();
        } catch (UncheckedIOException e) {
            throw e.getCause();
        }
    }

    private static Path unused(Path directory, String name, String extension) {
        Path candidate = directory.resolve(name + extension);
        for (int i = 2; Files.exists(candidate); i++) {
            candidate = directory.resolve(name + "-" + i + extension);
        }
        return candidate;
    }

    /** Whether this is a link to something that does not exist. Unlike a symbolic link check, it covers junctions. */
    private static boolean isBrokenLink(Path path) {
        return Files.exists(path, LinkOption.NOFOLLOW_LINKS) && !Files.exists(path);
    }

    private static boolean containsFile(Path directory) throws IOException {
        try (Stream<Path> files = Files.walk(directory)) {
            return files.anyMatch(Files::isRegularFile);
        }
    }

    /** Fails if the world has broken links, or links to a directory that contains the world or its backups. */
    private static void checkLinks(Path world, Path backups) throws IOException, UserException {
        UserException[] problem = new UserException[1];
        walk(world, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attributes) throws IOException {
                // The backup would contain all older backups and the unfinished archive itself.
                return Files.isSameFile(dir, backups) ? stop("error.backup.link-loop", dir) : FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
                return check(file);
            }

            @Override
            public FileVisitResult visitFileFailed(Path file, IOException e) {
                // Other failures are left to the copying, because a running server may just have deleted the file.
                return e instanceof FileSystemLoopException ? stop("error.backup.link-loop", file) : check(file);
            }

            private FileVisitResult check(Path file) {
                return isBrokenLink(file) ? stop("error.backup.link-broken", file) : FileVisitResult.CONTINUE;
            }

            private FileVisitResult stop(String key, Path link) {
                problem[0] = new UserException(key, link);
                return FileVisitResult.TERMINATE;
            }
        });
        if (problem[0] != null) {
            throw problem[0];
        }
    }

    /** Visits everything in a world, also behind links. A link to a directory around it is reported as a failure. */
    private static void walk(Path world, SimpleFileVisitor<Path> visitor) throws IOException {
        Files.walkFileTree(world, Set.of(FileVisitOption.FOLLOW_LINKS), Integer.MAX_VALUE, visitor);
    }

    /** Returns the number of files added. */
    private static int add(ZipOutputStream zip, Path root, Path world) throws IOException {
        int[] count = new int[1];
        walk(world, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attributes) throws IOException {
                zip.putNextEntry(new ZipEntry(entryName(root, dir) + "/"));
                zip.closeEntry();
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
                if (attributes.isSymbolicLink()) {
                    // Only links that cannot be followed get here. This one broke after the check.
                    throw new NoSuchFileException(file.toString());
                }
                // The running server holds an exclusive lock on session.lock and recreates it on start.
                if (attributes.isRegularFile() && !file.endsWith("session.lock")) {
                    zip.putNextEntry(new ZipEntry(entryName(root, file)));
                    Files.copy(file, zip);
                    zip.closeEntry();
                    count[0]++;
                }
                return FileVisitResult.CONTINUE;
            }
        });
        return count[0];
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

    /** Deletes temporary files of a backup or restore that was cut off, for example by a power failure. */
    private static void deleteLeftovers(Path directory) throws IOException {
        List<Path> leftovers;
        try (Stream<Path> files = Files.list(directory)) {
            leftovers = files.filter(file -> {
                String name = file.getFileName().toString();
                return name.startsWith(EXTRACTED_PREFIX) || UNFINISHED_BACKUP.matcher(name).matches();
            }).toList();
        }
        for (Path leftover : leftovers) {
            try {
                deleteRecursively(leftover);
            } catch (IOException e) {
                // It only takes up space, which is no reason to refuse a new backup. The next one tries again.
            }
        }
    }

    /** Deletes a file, a link, or a directory with its contents, and collects what could not be deleted. */
    private static void delete(Path path, List<Path> failed) {
        try {
            if (isRealDirectory(attributes(path))) {
                int before = failed.size();
                for (Path child : children(path)) {
                    delete(child, failed);
                }
                if (failed.size() > before) {
                    return;
                }
            }
            Files.deleteIfExists(path);
        } catch (NoSuchFileException e) {
            // Something else has deleted it, which is just as good.
        } catch (IOException e) {
            failed.add(path);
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
