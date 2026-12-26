package io.github.justedlev.spawnkeeper.server;

import io.github.justedlev.spawnkeeper.model.ServerProfile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JavaVersionTest {

    @TempDir
    Path directory;

    @Test
    void readsVersionOfChosenJava() throws Exception {
        Path java = executable("jdk/bin/java");
        assertEquals(Optional.empty(), version(java.toString()));
        Files.writeString(directory.resolve("jdk/release"), "IMPLEMENTOR=\"Test\"\nJAVA_VERSION=\"21.0.5\"\n");
        assertEquals(Optional.of("21.0.5"), version(java.toString()));

        Path old = executable("jdk8/jre/bin/java");
        Files.writeString(directory.resolve("jdk8/release"), "JAVA_VERSION=\"1.8.0_402\"\n");
        assertEquals(Optional.of("1.8.0_402"), version(old.toString()));
    }

    @Test
    void staysUnknownWithoutUsableFile() throws Exception {
        Path java = executable("jdk/bin/java");
        for (String content : new String[]{"", "OS_NAME=\"Linux\"", "JAVA_VERSION=\\u00zz"}) {
            Files.writeString(directory.resolve("jdk/release"), content);
            assertEquals(Optional.empty(), version(java.toString()));
        }
        assertEquals(Optional.empty(), version(directory.resolve("missing/bin/java").toString()));
        assertEquals(Optional.empty(), version("java"));
        assertEquals(Optional.empty(), version("a\0b"));
    }

    @Test
    void knowsDefaultJava() {
        // The tests need a complete JDK, which always contains the file.
        assertTrue(Runtime.version().toString().startsWith(version("").orElseThrow()));
    }

    private Path executable(String name) throws IOException {
        Path file = directory.resolve(name);
        Files.createDirectories(file.getParent());
        return Files.createFile(file);
    }

    private Optional<String> version(String javaPath) {
        return JavaVersion.of(ServerProfile.create("Test", directory.resolve("server.jar"))
                .withPaths(directory.toString(), javaPath));
    }
}
