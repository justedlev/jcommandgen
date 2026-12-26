package io.github.justedlev.spawnkeeper.download;

import io.github.justedlev.spawnkeeper.UserException;
import io.github.justedlev.spawnkeeper.download.FakeInstaller.Behavior;
import io.github.justedlev.spawnkeeper.download.ServerSource.Version;
import io.github.justedlev.spawnkeeper.model.ServerProfile;
import io.github.justedlev.spawnkeeper.server.LaunchCommand;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Timeout(120)
class QuiltCatalogTest {

    private static final Duration TIMEOUT = Duration.ofSeconds(30);
    private static final byte[] MINECRAFT = "minecraft content".getBytes(StandardCharsets.UTF_8);

    @TempDir
    Path parent;

    private Path directory;
    private FakeService service;
    private QuiltCatalog catalog;

    @BeforeEach
    void setUp() throws Exception {
        directory = parent.resolve("My сервер");
        service = new FakeService();
        service.serve("/manifest", "{'versions':[{'id':'1.21.1','type':'release','url':'B/minecraft'}]}");
        serveMinecraft(21, hash("SHA-1", MINECRAFT));
        service.serve("/server.jar", MINECRAFT);
        service.serve(
                "/v3/versions/game", "[{'version':'26.4-pre-1','stable':false},"
                        + "{'version':'1.21.1','stable':true}]"
        );
        serveInstaller(Behavior.SUCCEED);
        catalog = new QuiltCatalog(
                service.uri(),
                new VersionCatalog(service.uri().resolve("manifest"), TIMEOUT), TIMEOUT
        );
    }

    @AfterEach
    void tearDown() {
        service.close();
    }

    private static String hash(String algorithm, byte[] content) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance(algorithm).digest(content));
    }

    private void serveMinecraft(int javaVersion, String sha1) {
        service.serve(
                "/minecraft", "{'javaVersion':{'majorVersion':" + javaVersion + "},'downloads':{'server':"
                        + "{'url':'B/server.jar','size':" + MINECRAFT.length + ",'sha1':'" + sha1 + "'}}}"
        );
    }

    private void serveInstaller(Behavior behavior) throws Exception {
        byte[] jar = FakeInstaller.jar(behavior, FakeInstaller.QUILT);
        service.serve("/installer.jar", jar);
        serveInstallers(hash("SHA-256", jar));
    }

    private void serveInstallers(String sha256) {
        service.serve(
                "/v3/versions/installer", "[{'version':'0.16.0-beta.1','url':'B/beta.jar'},"
                        + "{'version':'0.15.1','url':'B/installer.jar','hashes':{'sha256':'" + sha256 + "'}},"
                        + "{'version':'0.15.0','url':'B/old.jar'}]"
        );
    }

    private Version version(String id) throws Exception {
        return catalog.versions().stream().filter(version -> version.id().equals(id)).findFirst().orElseThrow();
    }

    private UserException failure(String id) throws Exception {
        Version version = version(id);
        return assertThrows(
                UserException.class, () -> catalog.download(
                        version, directory, share -> {
                        }
                )
        );
    }

    @Test
    void listsVersions() throws Exception {
        List<Version> versions = catalog.versions();
        assertEquals(List.of("26.4-pre-1", "1.21.1"), versions.stream().map(Version::id).toList());
        assertEquals(List.of(false, true), versions.stream().map(Version::stable).toList());
    }

    @Test
    void installsServerThatCanBeStarted() throws Exception {
        var download = catalog.download(
                version("1.21.1"), directory, share -> {
                }
        );
        assertEquals(directory.resolve("quilt-server-launch.jar"), download.jar());
        assertEquals(21, download.javaVersion());
        try (var files = Files.list(directory)) {
            // The installer and its messages are not needed anymore.
            assertEquals(
                    List.of("libraries", "quilt-server-launch.jar", "server.jar"),
                    files.map(file -> file.getFileName().toString()).sorted().toList()
            );
        }
        assertArrayEquals(MINECRAFT, Files.readAllBytes(directory.resolve("server.jar")));
        List<String> command = LaunchCommand.of(ServerProfile.create("Quilt", download.jar()));
        assertEquals("quilt-server-launch.jar", command.get(command.indexOf("-jar") + 1));
    }

    /**
     * The installer itself works with any Java, so the user can choose another one for the server afterwards.
     */
    @Test
    void installsServerThatNeedsNewerJava() throws Exception {
        serveMinecraft(99, hash("SHA-1", MINECRAFT));
        assertEquals(
                99, catalog.download(
                        version("1.21.1"), directory, share -> {
                        }
                ).javaVersion()
        );
    }

    @Test
    void noticesFailureThatInstallerDoesNotReport() throws Exception {
        serveInstaller(Behavior.FAIL);
        UserException failure = failure("1.21.1");
        assertEquals("error.install.failed", failure.key());
        assertEquals("Installing libraries\njava.io.IOException: Read timed out", failure.arguments()[0]);
        assertFalse(Files.exists(directory));

        // The user can try again with the same name.
        serveInstaller(Behavior.SUCCEED);
        assertTrue(Files.exists(catalog.download(
                version("1.21.1"), directory, share -> {
                }
        ).jar()));
    }

    @Test
    void neverRunsDamagedInstaller() throws Exception {
        serveInstallers("00");
        assertEquals("error.download.checksum", failure("1.21.1").key());
        assertFalse(Files.exists(directory));
    }

    @Test
    void rejectsDamagedMinecraft() throws Exception {
        serveMinecraft(21, "00");
        assertEquals("error.download.checksum", failure("1.21.1").key());
        assertFalse(Files.exists(directory));
        assertNull(service.received("/installer.jar"));
    }

    @Test
    void failsIfMojangDoesNotHaveVersion() throws Exception {
        assertEquals("error.download.no-server", failure("26.4-pre-1").key());
        assertFalse(Files.exists(directory));
    }

    @Test
    void keepsFilesOfFolderThatIsNotEmpty() throws Exception {
        Files.createDirectory(directory);
        Files.writeString(directory.resolve("world"), "mine");
        assertEquals("error.folder.exists", failure("1.21.1").key());
        assertEquals("mine", Files.readString(directory.resolve("world")));
    }

    @Test
    void stopsInstallerWhenCanceled() throws Exception {
        serveInstaller(Behavior.WAIT);
        Version version = version("1.21.1");
        CompletableFuture<Throwable> result = new CompletableFuture<>();
        Thread work = new Thread(() -> {
            try {
                catalog.download(
                        version, directory, share -> {
                        }
                );
                result.complete(null);
            } catch (Throwable e) {
                result.complete(e);
            }
        });
        work.start();
        Path waiting = directory.resolve("waiting");
        while (!Files.exists(waiting) || Files.size(waiting) == 0) {
            assertFalse(result.isDone(), () -> "Ended early: " + result.join());
            Thread.sleep(20);
        }
        ProcessHandle installer = ProcessHandle.of(Long.parseLong(Files.readString(waiting))).orElseThrow();
        work.interrupt();
        assertInstanceOf(InterruptedException.class, result.get(30, TimeUnit.SECONDS));
        assertFalse(installer.isAlive());
        assertFalse(Files.exists(directory));
    }
}
