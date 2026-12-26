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

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Timeout(120)
class ForgeCatalogTest {

    private static final Duration TIMEOUT = Duration.ofSeconds(30);
    private static final String REPOSITORY = "/net/minecraftforge/forge/";
    private static final String INSTALLER = REPOSITORY + "1.20.1-47.4.0/forge-1.20.1-47.4.0-installer.jar";

    /**
     * Records whether the installation was announced.
     */
    private static final class Steps implements ServerSource.Progress {

        private boolean installing;

        @Override
        public void accept(double share) {
        }

        @Override
        public void installing() {
            installing = true;
        }
    }

    @TempDir
    Path parent;

    private Path directory;
    private FakeService service;
    private ForgeCatalog catalog;

    @BeforeEach
    void setUp() throws Exception {
        directory = parent.resolve("My сервер");
        service = new FakeService();
        VersionCatalog minecraft = new VersionCatalog(service.uri().resolve("manifest"), TIMEOUT);
        catalog = new ForgeCatalog(service.uri(), service.uri().resolve("promotions"), minecraft, TIMEOUT);
        service.serve(
                REPOSITORY + "maven-metadata.xml", metadata(
                        "1.20.1-47.4.0",
                        "1.9-12.16.1.1938-1.9.0",
                        "1.20.1-47.4.10",
                        "1.20.1-47.4.9",
                        "1.16.5-36.2.42",
                        "1.17.1-37.1.1",
                        "1.21-51.0.9",
                        "1.21-51.0.33",
                        "26.1-62.0.9",
                        "1.7.10_pre4-10.12.2.1149-prerelease",
                        "1.18.2-40.3.12"
                )
        );
        service.serve(
                "/promotions", "{'promos':{'1.20.1-recommended':'47.4.0','1.20.1-latest':'47.4.10',"
                        + "'1.17.1-recommended':'37.1.1','1.18.2-recommended':'40.9.9','1.16.5-recommended':'36.2.42'}}"
        );
        serveMinecraft(17);
    }

    @AfterEach
    void tearDown() {
        service.close();
    }

    private static byte[] metadata(String... versions) {
        return ("<?xml version=\"1.0\" encoding=\"UTF-8\"?><metadata><versioning><latest>0</latest><versions><version>"
                + String.join("</version>\n<version>", versions)
                + "</version></versions></versioning></metadata>").getBytes(StandardCharsets.UTF_8);
    }

    private void serveMinecraft(int javaVersion) {
        service.serve("/manifest", "{'versions':[{'id':'1.20.1','type':'release','url':'B/minecraft'}]}");
        service.serve("/minecraft", "{'javaVersion':{'majorVersion':" + javaVersion + "}}");
    }

    private void serveInstaller(Behavior behavior) throws Exception {
        byte[] jar = FakeInstaller.jar(behavior, FakeInstaller.FORGE);
        service.serve(INSTALLER, jar);
        service.serve(
                INSTALLER + ".sha256", HexFormat.of()
                        .formatHex(MessageDigest.getInstance("SHA-256").digest(jar)).getBytes(StandardCharsets.UTF_8)
        );
    }

    private Version version(String id) throws Exception {
        return catalog.versions().stream().filter(version -> version.id().equals(id)).findFirst().orElseThrow();
    }

    private UserException failure(ServerSource.Progress progress) throws Exception {
        Version version = version("1.20.1");
        return assertThrows(UserException.class, () -> catalog.download(version, directory, progress));
    }

    @Test
    void prefersRecommendedBuilds() throws Exception {
        List<Version> versions = catalog.versions();
        // Versions before 1.17 have no run scripts, and the newest version comes first.
        assertEquals(
                List.of("26.1", "1.21", "1.20.1", "1.18.2", "1.17.1"),
                versions.stream().map(Version::id).toList()
        );
        // A recommended build that the repository does not have cannot be installed.
        assertEquals(List.of(false, false, true, false, true), versions.stream().map(Version::stable).toList());
        assertEquals(service.uri().resolve(INSTALLER), versions.get(2).details());
        assertTrue(versions.get(1).details().toString().endsWith("/1.21-51.0.33/forge-1.21-51.0.33-installer.jar"));
    }

    @Test
    void rejectsMetadataWithDocumentType() {
        service.serve(
                REPOSITORY + "maven-metadata.xml", ("<!DOCTYPE m [<!ENTITY e SYSTEM \"" + service.uri()
                        + "secret\">]><metadata><version>&e;</version></metadata>").getBytes(StandardCharsets.UTF_8)
        );
        assertThrows(IOException.class, catalog::versions);
        assertNull(service.received("/secret"));
    }

    @Test
    void installsServerThatCanBeStarted() throws Exception {
        serveInstaller(Behavior.SUCCEED);
        Steps steps = new Steps();
        var download = catalog.download(version("1.20.1"), directory, steps);
        String script = LaunchCommand.isWindows() ? "run.bat" : "run.sh";
        assertEquals(directory.resolve(script), download.jar());
        assertEquals(17, download.javaVersion());
        assertTrue(steps.installing);
        try (var files = Files.list(directory)) {
            // The installer and its messages are not needed anymore.
            assertEquals(
                    List.of("libraries", "run.bat", "run.sh"),
                    files.map(file -> file.getFileName().toString()).sorted().toList()
            );
        }
        assertTrue(LaunchCommand.of(ServerProfile.create("Forge", download.jar())).stream()
                .anyMatch(argument -> argument.startsWith("@" + FakeInstaller.FORGE)));
    }

    @Test
    void showsLastMessagesAndDeletesFilesOfFailedInstallation() throws Exception {
        serveInstaller(Behavior.FAIL);
        UserException failure = failure(new Steps());
        assertEquals("error.install.failed", failure.key());
        assertEquals(
                "Установка\njava.io.IOException: Read timed out\nThere was an error during installation",
                failure.arguments()[0]
        );
        assertFalse(Files.exists(directory));

        // The user can try again with the same name.
        serveInstaller(Behavior.SUCCEED);
        assertTrue(Files.exists(catalog.download(version("1.20.1"), directory, new Steps()).jar()));
    }

    @Test
    void failsIfInstallerCreatesNoServer() throws Exception {
        serveInstaller(Behavior.FORGET_FILES);
        assertEquals("error.install.failed", failure(new Steps()).key());
        assertFalse(Files.exists(directory));
    }

    @Test
    void neverRunsDamagedInstaller() throws Exception {
        serveInstaller(Behavior.SUCCEED);
        service.serve(INSTALLER + ".sha256", "00".getBytes(StandardCharsets.UTF_8));
        // An empty folder that was there before stays.
        Files.createDirectory(directory);
        Steps steps = new Steps();
        assertEquals("error.download.checksum", failure(steps).key());
        assertFalse(steps.installing);
        try (var files = Files.list(directory)) {
            assertEquals(0, files.count());
        }
    }

    @Test
    void stopsInstallerWhenCanceled() throws Exception {
        serveInstaller(Behavior.WAIT);
        Version version = version("1.20.1");
        CompletableFuture<Throwable> result = new CompletableFuture<>();
        Thread work = new Thread(() -> {
            try {
                catalog.download(version, directory, new Steps());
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

    @Test
    void keepsFilesOfFolderThatIsNotEmpty() throws Exception {
        serveInstaller(Behavior.FAIL);
        Files.createDirectory(directory);
        Files.writeString(directory.resolve("world"), "mine");
        assertEquals("error.folder.exists", failure(new Steps()).key());
        assertEquals("mine", Files.readString(directory.resolve("world")));
    }

    @Test
    void needsSuitableJava() throws Exception {
        serveInstaller(Behavior.SUCCEED);
        serveMinecraft(99);
        assertEquals("error.install.java", failure(new Steps()).key());
        assertFalse(Files.exists(directory));
        assertNull(service.received(INSTALLER));
    }
}
