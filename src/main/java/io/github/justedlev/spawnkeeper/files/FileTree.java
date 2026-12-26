package io.github.justedlev.spawnkeeper.files;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.io.UncheckedIOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Walks through and deletes folders without ever following a link, so that nothing outside of them is touched.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class FileTree {

    /**
     * The attributes of the file itself, also if it is a link.
     */
    static BasicFileAttributes attributes(Path path) throws IOException {
        return Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
    }

    /**
     * Whether this is a directory and not a link to one. Java reports Windows junctions as "other" directories.
     */
    static boolean isRealDirectory(BasicFileAttributes attributes) {
        return attributes.isDirectory() && !attributes.isOther();
    }

    static boolean isRealDirectory(Path path) throws IOException {
        return isRealDirectory(attributes(path));
    }

    static List<Path> children(Path directory) throws IOException {
        try (Stream<Path> files = Files.list(directory)) {
            return files.sorted().toList();
        } catch (UncheckedIOException e) {
            throw e.getCause();
        }
    }

    /**
     * Measures a file or a directory with its contents, and leaves out what cannot be read. Interrupting the thread
     * stops it.
     */
    static long size(Path path) throws IOException {
        long[] size = new long[1];
        Deque<Path> directories = new ArrayDeque<>(List.of(path));
        SimpleFileVisitor<Path> visitor = new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path directory, BasicFileAttributes attributes) {
                return isRealDirectory(attributes) ? FileVisitResult.CONTINUE : FileVisitResult.SKIP_SUBTREE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
                if (isRealDirectory(attributes)) {
                    directories.push(file);
                } else {
                    size[0] += attributes.size();
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFileFailed(Path file, IOException e) {
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path directory, IOException e) {
                return FileVisitResult.CONTINUE;
            }
        };
        while (!directories.isEmpty()) {
            if (Thread.interrupted()) {
                throw new InterruptedIOException("Measuring was stopped");
            }
            // One level at a time. Otherwise, all directories above the current one would stay open, and Windows could
            // not delete them.
            Files.walkFileTree(directories.pop(), Set.of(), 1, visitor);
        }
        return size[0];
    }

    /**
     * Deletes a file, a link, or a directory with its contents, and collects what could not be deleted.
     */
    static void delete(Path path, List<Path> failed) {
        try {
            if (isRealDirectory(path)) {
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
}
