package spawnkeeper.download;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import spawnkeeper.UserException;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.*;

class VersionCatalogTest {

    private static final byte[] JAR = "server content".getBytes(StandardCharsets.UTF_8);

    @TempDir
    Path directory;

    private HttpServer http;
    private String base;

    @BeforeEach
    void setUp() throws Exception {
        http = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        base = "http://" + http.getAddress().getAddress().getHostAddress() + ":" + http.getAddress().getPort();
        String sha1 = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(JAR));
        serve("/manifest", ("{'versions':[{'id':'26w01a','type':'snapshot','url':'B/bad'},"
                + "{'id':'2.0','type':'release','url':'B/good'},{'id':'1.0','type':'release','url':'B/none'}]}"));
        serve("/good", "{'downloads':{'server':{'url':'B/jar','size':14,'sha1':'" + sha1 + "'}},"
                + "'javaVersion':{'majorVersion':25}}");
        serve("/bad", "{'downloads':{'server':{'url':'B/jar','size':14,'sha1':'00'}}}");
        serve("/none", "{'downloads':{}}");
        serve("/jar", new String(JAR, StandardCharsets.UTF_8));
        http.start();
    }

    @AfterEach
    void tearDown() {
        http.stop(0);
    }

    private void serve(String path, String content) {
        byte[] body = content.replace('\'', '"').replace("B/", base + "/").getBytes(StandardCharsets.UTF_8);
        http.createContext(path, exchange -> {
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
    }

    @Test
    void downloadsVerifiedServer() throws Exception {
        VersionCatalog catalog = new VersionCatalog(URI.create(base + "/manifest"));
        var versions = catalog.versions();
        assertFalse(versions.get(0).release());
        double[] progress = new double[1];
        var download = catalog.download(versions.get(1), directory.resolve("new"), value -> progress[0] = value);
        assertArrayEquals(JAR, Files.readAllBytes(download.jar()));
        assertEquals(25, download.javaVersion());
        assertEquals(1.0, progress[0]);
    }

    @Test
    void rejectsDamagedAndMissingDownloads() throws Exception {
        VersionCatalog catalog = new VersionCatalog(URI.create(base + "/manifest"));
        var versions = catalog.versions();
        assertEquals("error.download.checksum", assertThrows(UserException.class,
                () -> catalog.download(versions.get(0), directory, value -> { })).key());
        assertEquals("error.download.no-server", assertThrows(UserException.class,
                () -> catalog.download(versions.get(2), directory, value -> { })).key());
        try (var files = Files.list(directory)) {
            assertEquals(0, files.count());
        }
        assertThrows(IOException.class, () -> new VersionCatalog(URI.create(base + "/missing")).versions());
    }

}
