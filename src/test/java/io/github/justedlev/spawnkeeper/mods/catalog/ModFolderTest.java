package io.github.justedlev.spawnkeeper.mods.catalog;

import io.github.justedlev.spawnkeeper.UserException;
import io.github.justedlev.spawnkeeper.mods.catalog.ModFolder.Addition;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class ModFolderTest {

    @TempDir
    Path directory;

    private Path mods;
    private ModFolder folder;
    private Path source;

    @BeforeEach
    void setUp() throws IOException {
        mods = Files.createDirectory(directory.resolve("mods"));
        folder = new ModFolder(mods);
        source = Files.writeString(directory.resolve("source"), "new");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {"../evil.jar", "..\\evil.jar", "/tmp/evil.jar", "C:evil.jar", "a/b.jar", ".jar", ".hidden.jar",
                    "evil.exe", "", "nul.jar", "COM1.x.jar", "line\nbreak.jar", "zero\0.jar", "what?.jar"}
    )
    void refusesUnsafeNames(String name) throws IOException {
        assertEquals(
                "error.catalog.file-name", assertThrows(
                        UserException.class,
                        () -> folder.change(List.of(), List.of(new Addition(source, name)), null)
                ).key()
        );
        assertEquals(List.of(), names(mods));
        assertEquals(List.of("mods", "source"), names(directory));
    }

    @Test
    void acceptsUsualNames() throws Exception {
        for (String name : List.of("sodium-fabric-0.8.15+mc1.21.1.jar", "[1.21] Мод (a's).jar", "console.JAR")) {
            folder.change(List.of(), List.of(new Addition(source, name)), null);
        }
        assertEquals(3, folder.list().size());
    }

    @Test
    void listsOnlyActiveMods() throws Exception {
        for (String name : List.of("a.jar", "b.jar.disabled", ".c.jar", "notes.txt")) {
            Files.writeString(mods.resolve(name), name);
        }
        Files.createDirectory(mods.resolve("folder.jar"));
        assertEquals(List.of("a.jar"), folder.list().stream().map(ModFolder.Entry::fileName).toList());
        assertEquals(List.of(), new ModFolder(directory.resolve("missing")).list());
    }

    @Test
    void neverOverwritesOtherFiles() throws IOException {
        Files.writeString(mods.resolve("a.jar"), "user");
        assertEquals(
                "error.catalog.file-exists", assertThrows(
                        UserException.class,
                        () -> folder.change(List.of(), List.of(new Addition(source, "a.jar")), null)
                ).key()
        );
        assertEquals(
                "error.catalog.file-exists", assertThrows(
                        UserException.class, () -> folder.change(
                                List.of(),
                                List.of(new Addition(source, "b.jar"), new Addition(source, "B.jar")), null
                        )
                ).key()
        );
        assertEquals("user", Files.readString(mods.resolve("a.jar")));
        assertEquals(List.of("a.jar"), names(mods));
    }

    /**
     * A server can run as another user than the application.
     */
    @Test
    void addedModsHaveTheUsualPermissions() throws Exception {
        assumeTrue(Files.getFileStore(mods).supportsFileAttributeView("posix"));
        folder.change(List.of(), List.of(new Addition(source, "a.jar")), null);
        Path usual = Files.createFile(mods.resolve("usual"));
        assertEquals(Files.getPosixFilePermissions(usual), Files.getPosixFilePermissions(mods.resolve("a.jar")));
    }

    @Test
    void replacesFileWithSameName() throws Exception {
        Files.writeString(mods.resolve("a.jar"), "old");
        folder.change(folder.list(), List.of(new Addition(source, "a.jar")), null);
        assertEquals("new", Files.readString(mods.resolve("a.jar")));
        assertEquals(List.of("a.jar"), names(mods));
    }

    @Test
    void keepsReplacedFiles() throws Exception {
        Files.writeString(mods.resolve("a.jar"), "old");
        folder.change(folder.list(), List.of(new Addition(source, "b.jar")), directory.resolve("kept"));
        assertEquals(List.of("b.jar"), names(mods));
        assertEquals("old", Files.readString(directory.resolve("kept").resolve("a.jar")));
    }

    @Test
    void restoresEverythingAfterFailure() throws Exception {
        Files.writeString(mods.resolve("a.jar"), "old a");
        Files.writeString(mods.resolve("b.jar"), "old b");
        // The second file cannot be moved there, after the first one has been.
        Path kept = Files.createDirectory(directory.resolve("kept"));
        Files.writeString(Files.createDirectory(kept.resolve("b.jar")).resolve("x"), "x");
        assertThrows(
                IOException.class,
                () -> folder.change(folder.list(), List.of(new Addition(source, "a.jar")), kept)
        );
        assertEquals("old a", Files.readString(mods.resolve("a.jar")));
        assertEquals("old b", Files.readString(mods.resolve("b.jar")));
        assertEquals(List.of("a.jar", "b.jar"), names(mods));
    }

    @Test
    void refusesFilesThatChangedMeanwhile() throws Exception {
        Files.writeString(mods.resolve("a.jar"), "old");
        var entries = folder.list();
        Files.writeString(mods.resolve("a.jar"), "changed by the user");
        assertEquals(
                "error.catalog.changed", assertThrows(
                        UserException.class,
                        () -> folder.change(entries, List.of(), null)
                ).key()
        );
        assertEquals("changed by the user", Files.readString(mods.resolve("a.jar")));
    }

    static List<String> names(Path directory) throws IOException {
        try (Stream<Path> files = Files.list(directory)) {
            return files.map(file -> file.getFileName().toString()).sorted().toList();
        }
    }
}
