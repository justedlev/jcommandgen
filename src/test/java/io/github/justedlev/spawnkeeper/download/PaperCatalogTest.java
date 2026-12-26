package io.github.justedlev.spawnkeeper.download;

import io.github.justedlev.spawnkeeper.UserException;
import io.github.justedlev.spawnkeeper.download.ServerSource.Version;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PaperCatalogTest {

    private static final byte[] JAR = "paper content".getBytes(StandardCharsets.UTF_8);
    private static final String VERSIONS = "/v3/projects/paper/versions/";

    @TempDir
    Path directory;

    private FakeService service;
    private PaperCatalog catalog;

    @BeforeEach
    void setUp() throws Exception {
        service = new FakeService();
        catalog = new PaperCatalog(PaperCatalog.Project.PAPER, service.uri(), Duration.ofSeconds(30));
        service.serve(
                "/graphql", "{'data':{'project':{'versions':{'nodes':["
                        + "{'key':'3.0','stable':{'nodes':[]},'latest':{'nodes':[{'number':9}]}},"
                        + "{'key':'2.0','stable':{'nodes':[{'number':7}]},'latest':{'nodes':[{'number':8}]}},"
                        + "{'key':'1.0','stable':{'nodes':[]},'latest':{'nodes':[]}}]}}}}"
        );
        String sha256 = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(JAR));
        service.serve(VERSIONS + "2.0", "{'version':{'id':'2.0','java':{'version':{'minimum':21}}}}");
        service.serve(VERSIONS + "2.0/builds/7", build(sha256));
        service.serve(VERSIONS + "3.0", "{'version':{'id':'3.0','java':null}}");
        service.serve(VERSIONS + "3.0/builds/9", build("00"));
        service.serve("/paper.jar", JAR);
    }

    private static String build(String sha256) {
        return "{'downloads':{'server:default':{'url':'B/paper.jar','size':13,'checksums':{'sha256':'"
                + sha256 + "'}}}}";
    }

    @AfterEach
    void tearDown() {
        service.close();
    }

    @Test
    void marksVersionsWithoutStableBuild() throws Exception {
        List<Version> versions = catalog.versions();
        // A version without any build cannot be downloaded.
        assertEquals(List.of("3.0", "2.0"), versions.stream().map(Version::id).toList());
        assertFalse(versions.get(0).stable());
        assertTrue(versions.get(1).stable());
        assertTrue(service.received("/graphql").startsWith("{\"query\":"));
        assertTrue(service.received("/graphql").endsWith("\"variables\":{\"project\":\"paper\"}}"));
    }

    @Test
    void downloadsNewestStableBuild() throws Exception {
        double[] progress = new double[1];
        var download = catalog.download(catalog.versions().get(1), directory, value -> progress[0] = value);
        assertEquals(directory.resolve("server.jar"), download.jar());
        assertArrayEquals(JAR, Files.readAllBytes(download.jar()));
        assertEquals(21, download.javaVersion());
        assertEquals(1.0, progress[0]);
    }

    @Test
    void downloadsFolia() throws Exception {
        String sha256 = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(JAR));
        service.serve("/v3/projects/folia/versions/2.0", "{'version':{'java':{'version':{'minimum':25}}}}");
        service.serve("/v3/projects/folia/versions/2.0/builds/7", build(sha256));
        catalog = new PaperCatalog(PaperCatalog.Project.FOLIA, service.uri(), Duration.ofSeconds(30));
        var download = catalog.download(
                catalog.versions().get(1), directory, value -> {
                }
        );
        assertTrue(service.received("/graphql").endsWith("\"variables\":{\"project\":\"folia\"}}"));
        assertArrayEquals(JAR, Files.readAllBytes(download.jar()));
        assertEquals(25, download.javaVersion());
    }

    @Test
    void rejectsDamagedDownload() throws Exception {
        Version version = catalog.versions().get(0);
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
    void reportsRejectedQuery() {
        service.serve("/graphql", "{'errors':[{'message':'too complex'}]}");
        assertTrue(assertThrows(IOException.class, catalog::versions).getMessage().contains("too complex"));
    }
}
