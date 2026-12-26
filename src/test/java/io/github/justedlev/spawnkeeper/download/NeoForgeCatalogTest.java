package io.github.justedlev.spawnkeeper.download;

import io.github.justedlev.spawnkeeper.UserException;
import io.github.justedlev.spawnkeeper.download.FakeInstaller.Behavior;
import io.github.justedlev.spawnkeeper.download.ServerSource.Version;
import io.github.justedlev.spawnkeeper.model.ServerProfile;
import io.github.justedlev.spawnkeeper.mods.local.GameSetup;
import io.github.justedlev.spawnkeeper.mods.local.Loader;
import io.github.justedlev.spawnkeeper.mods.local.ServerSetup;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The installation itself is the same as for Forge, so {@link ForgeCatalogTest} covers its failures.
 */
@Timeout(120)
class NeoForgeCatalogTest {

    private static final Duration TIMEOUT = Duration.ofSeconds(30);
    private static final String REPOSITORY = "/net/neoforged/neoforge/";
    private static final String INSTALLER = REPOSITORY + "21.1.268/neoforge-21.1.268-installer.jar";

    @TempDir
    Path parent;

    private Path directory;
    private FakeService service;
    private NeoForgeCatalog catalog;

    @BeforeEach
    void setUp() throws Exception {
        directory = parent.resolve("My сервер");
        service = new FakeService();
        service.serve("/manifest", "{'versions':[{'id':'1.21.1','type':'release','url':'B/minecraft'}]}");
        service.serve("/minecraft", "{'javaVersion':{'majorVersion':21}}");
        catalog = new NeoForgeCatalog(
                service.uri(),
                new VersionCatalog(service.uri().resolve("manifest"), TIMEOUT), TIMEOUT
        );
        // In no particular order, like in the real repository.
        serveVersions(
                "26.1.0.0-alpha.1+snapshot-1", "26.1.0.0-alpha.15+pre-3", "0.25w14craftmine.3-beta",
                "21.1.99", "21.1.268", "21.1.300-beta", "21.1.100", "21.0.167", "20.3.8-beta", "20.3.10-beta",
                "26.1.2.130", "26.1.0.19-beta", "26.4.1.5-beta", "21.11.48", "21.10.64"
        );
    }

    @AfterEach
    void tearDown() {
        service.close();
    }

    private void serveVersions(String... versions) {
        service.serve(
                REPOSITORY + "maven-metadata.xml", ("<metadata><versioning><versions><version>"
                        + String.join("</version>\n<version>", versions)
                        + "</version></versions></versioning></metadata>").getBytes(StandardCharsets.UTF_8)
        );
    }

    private void serveInstaller() throws Exception {
        byte[] jar = FakeInstaller.jar(Behavior.SUCCEED, FakeInstaller.NEOFORGE);
        service.serve(INSTALLER, jar);
        service.serve(
                INSTALLER + ".sha256", HexFormat.of()
                        .formatHex(MessageDigest.getInstance("SHA-256").digest(jar)).getBytes(StandardCharsets.UTF_8)
        );
    }

    private Version version(String id) throws Exception {
        return catalog.versions().stream().filter(version -> version.id().equals(id)).findFirst().orElseThrow();
    }

    @Test
    void prefersStableBuilds() throws Exception {
        List<Version> versions = catalog.versions();
        // Builds for snapshots and jokes are left out.
        assertEquals(
                List.of("26.4.1", "26.1.2", "26.1", "1.21.11", "1.21.10", "1.21.1", "1.21", "1.20.3"),
                versions.stream().map(Version::id).toList()
        );
        assertEquals(
                List.of("26.1.2", "1.21.11", "1.21.10", "1.21.1", "1.21"),
                versions.stream().filter(Version::stable).map(Version::id).toList()
        );
        // A stable build is chosen even if a beta build is newer.
        assertEquals(service.uri().resolve(INSTALLER), version("1.21.1").details());
        assertEquals(
                service.uri().resolve(REPOSITORY + "20.3.10-beta/neoforge-20.3.10-beta-installer.jar"),
                version("1.20.3").details()
        );
    }

    @Test
    void installsServerThatIsRecognized() throws Exception {
        serveInstaller();
        var download = catalog.download(
                version("1.21.1"), directory, share -> {
                }
        );
        assertEquals(directory.resolve(LaunchCommand.isWindows() ? "run.bat" : "run.sh"), download.jar());
        assertEquals(21, download.javaVersion());
        ServerProfile profile = ServerProfile.create("NeoForge", download.jar());
        assertEquals(new GameSetup(Loader.NEOFORGE, "1.21.1"), ServerSetup.detectCertain(profile));
        assertTrue(LaunchCommand.of(profile).stream()
                .anyMatch(argument -> argument.startsWith("@" + FakeInstaller.NEOFORGE)));
    }

    @Test
    void neverRunsDamagedInstaller() throws Exception {
        serveInstaller();
        service.serve(INSTALLER + ".sha256", "00".getBytes(StandardCharsets.UTF_8));
        Version version = version("1.21.1");
        UserException failure = assertThrows(
                UserException.class,
                () -> catalog.download(
                        version, directory, share -> {
                        }
                )
        );
        assertEquals("error.download.checksum", failure.key());
        assertFalse(Files.exists(directory));
    }
}
