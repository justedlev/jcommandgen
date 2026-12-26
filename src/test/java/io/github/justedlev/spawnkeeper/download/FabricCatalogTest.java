package io.github.justedlev.spawnkeeper.download;

import io.github.justedlev.spawnkeeper.UserException;
import io.github.justedlev.spawnkeeper.download.ServerSource.Version;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class FabricCatalogTest {

    private static final Duration TIMEOUT = Duration.ofSeconds(30);
    private static final String CONTENT = "launcher content";

    @TempDir
    Path directory;

    private FakeService service;
    private FabricCatalog catalog;

    @BeforeEach
    void setUp() throws Exception {
        service = new FakeService();
        VersionCatalog minecraft = new VersionCatalog(service.uri().resolve("manifest"), TIMEOUT);
        catalog = new FabricCatalog(service.uri(), minecraft, TIMEOUT);
        service.serve(
                "/v2/versions/loader", "[{'version':'0.9','stable':false},{'version':'0.8','stable':true},"
                        + "{'version':'0.7','stable':true}]"
        );
        service.serve("/v2/versions/installer", "[{'version':'2.0','stable':true}]");
        service.serve(
                "/v2/versions/game", "[{'version':'3.0 Pre 1','stable':false},{'version':'2.0','stable':true},"
                        + "{'version':'special','stable':false}]"
        );
        service.serve("/manifest", "{'versions':[{'id':'2.0','type':'release','url':'B/minecraft'}]}");
        service.serve("/minecraft", "{'javaVersion':{'majorVersion':21}}");
    }

    @AfterEach
    void tearDown() {
        service.close();
    }

    /**
     * Creates a launcher without compression, so a test can damage its content.
     */
    private static byte[] launcher(String gameVersion) throws IOException {
        ByteArrayOutputStream content = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(content)) {
            for (String[] file : new String[][]{{"Launcher.class", CONTENT},
                    {"install.properties", "fabric-loader-version=0.8\ngame-version=" + gameVersion}}) {
                byte[] data = file[1].getBytes(StandardCharsets.UTF_8);
                CRC32 checksum = new CRC32();
                checksum.update(data);
                ZipEntry entry = new ZipEntry(file[0]);
                entry.setMethod(ZipEntry.STORED);
                entry.setSize(data.length);
                entry.setCrc(checksum.getValue());
                zip.putNextEntry(entry);
                zip.write(data);
            }
        }
        return content.toByteArray();
    }

    private void serveLauncher(String version, byte[] content) {
        service.serve("/v2/versions/loader/" + version + "/0.8/2.0/server/jar", content);
    }

    private void assertRejected(byte[] content) throws Exception {
        serveLauncher("2.0", content);
        Version version = catalog.versions().get(1);
        assertEquals(
                "error.download.checksum", assertThrows(
                        UserException.class,
                        () -> catalog.download(
                                version, directory, value -> {
                                }
                        )
                ).key()
        );
        try (var files = Files.list(directory)) {
            assertEquals(0, files.count());
        }
    }

    @Test
    void downloadsLauncherWithNewestStableLoader() throws Exception {
        byte[] launcher = launcher("2.0");
        serveLauncher("2.0", launcher);
        List<Version> versions = catalog.versions();
        assertEquals(List.of(false, true, false), versions.stream().map(Version::stable).toList());
        var download = catalog.download(
                versions.get(1), directory, value -> {
                }
        );
        assertEquals(directory.resolve("server.jar"), download.jar());
        assertArrayEquals(launcher, Files.readAllBytes(download.jar()));
        assertEquals(21, download.javaVersion());
    }

    @Test
    void downloadsVersionsThatMojangDoesNotList() throws Exception {
        serveLauncher("3.0%20Pre%201", launcher("3.0 Pre 1"));
        assertEquals(
                0, catalog.download(
                        catalog.versions().get(0), directory, value -> {
                        }
                ).javaVersion()
        );
    }

    @Test
    void rejectsDamagedLauncher() throws Exception {
        byte[] launcher = launcher("2.0");
        byte[] changed = launcher.clone();
        changed[new String(launcher, StandardCharsets.ISO_8859_1).indexOf(CONTENT)]++;
        assertRejected(changed);
        assertRejected(Arrays.copyOf(launcher, launcher.length / 2));
        assertRejected("<html>".getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void rejectsLauncherForOtherVersion() throws Exception {
        assertRejected(launcher("1.0"));
    }
}
