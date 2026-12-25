package io.github.justedlev.spawnkeeper.files;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.List;
import java.util.stream.Stream;

/** Walks through and deletes folders without ever following a link, so that nothing outside of them is touched. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class FileTree {

    /** The attributes of the file itself, also if it is a link. */
    static BasicFileAttributes attributes(Path path) throws IOException {
        return Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
    }

    /** Whether this is a directory and not a link to one. Java reports Windows junctions as "other" directories. */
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

    /** Deletes a file, a link, or a directory with its contents, and collects what could not be deleted. */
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
