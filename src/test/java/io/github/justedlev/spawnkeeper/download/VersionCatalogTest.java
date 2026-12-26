package io.github.justedlev.spawnkeeper.download;

import com.sun.net.httpserver.HttpServer;
import io.github.justedlev.spawnkeeper.UserException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.channels.ClosedByInterruptException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VersionCatalogTest {

    private static final byte[] JAR = "server content".getBytes(StandardCharsets.UTF_8);

    /**
     * Longer than any test should take, so only a stalled download would reach it.
     */
    private static final Duration LONG = Duration.ofSeconds(30);

    @TempDir
    Path directory;

    private final CountDownLatch finished = new CountDownLatch(1);
    private final ExecutorService handlers = Executors.newCachedThreadPool();
    private HttpServer http;
    private String base;

    @BeforeEach
    void setUp() throws Exception {
        http = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        base = "http://" + http.getAddress().getAddress().getHostAddress() + ":" + http.getAddress().getPort();
        String sha1 = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(JAR));
        serve(
                "/manifest", ("{'versions':[{'id':'26w01a','type':'snapshot','url':'B/bad'},"
                        + "{'id':'2.0','type':'release','url':'B/good'},{'id':'1.0','type':'release','url':'B/none'}]}")
        );
        serve(
                "/good", "{'downloads':{'server':{'url':'B/jar','size':14,'sha1':'" + sha1 + "'}},"
                        + "'javaVersion':{'majorVersion':25}}"
        );
        serve("/bad", "{'downloads':{'server':{'url':'B/jar','size':14,'sha1':'00'}}}");
        serve("/none", "{'downloads':{}}");
        serve("/jar", new String(JAR, StandardCharsets.UTF_8));
        http.setExecutor(handlers);
        http.start();
    }

    @AfterEach
    void tearDown() {
        finished.countDown();
        http.stop(0);
        handlers.shutdownNow();
    }

    private VersionCatalog catalog(Duration stallTimeout) {
        return new VersionCatalog(URI.create(base + "/manifest"), stallTimeout);
    }

    /**
     * Sends the start of the server file, then nothing until the test ends.
     */
    private void stallDownload() {
        http.removeContext("/jar");
        http.createContext(
                "/jar", exchange -> {
                    exchange.sendResponseHeaders(200, JAR.length);
                    exchange.getResponseBody().write(JAR, 0, 5);
                    exchange.getResponseBody().flush();
                    awaitEnd();
                    exchange.close();
                }
        );
    }

    private void awaitEnd() {
        try {
            finished.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void assertNoFiles() throws IOException {
        try (var files = Files.list(directory)) {
            assertEquals(0, files.count());
        }
    }

    private void serve(String path, String content) {
        byte[] body = content.replace('\'', '"').replace("B/", base + "/").getBytes(StandardCharsets.UTF_8);
        http.createContext(
                path, exchange -> {
                    exchange.sendResponseHeaders(200, body.length);
                    exchange.getResponseBody().write(body);
                    exchange.close();
                }
        );
    }

    @Test
    void downloadsVerifiedServer() throws Exception {
        VersionCatalog catalog = catalog(LONG);
        var versions = catalog.versions();
        assertFalse(versions.get(0).stable());
        double[] progress = new double[1];
        var download = catalog.download(versions.get(1), directory.resolve("new"), value -> progress[0] = value);
        assertArrayEquals(JAR, Files.readAllBytes(download.jar()));
        assertEquals(25, download.javaVersion());
        assertEquals(1.0, progress[0]);
    }

    @Test
    void rejectsDamagedAndMissingDownloads() throws Exception {
        VersionCatalog catalog = catalog(LONG);
        var versions = catalog.versions();
        assertEquals(
                "error.download.checksum", assertThrows(
                        UserException.class,
                        () -> catalog.download(
                                versions.get(0), directory, value -> {
                                }
                        )
                ).key()
        );
        assertEquals(
                "error.download.no-server", assertThrows(
                        UserException.class,
                        () -> catalog.download(
                                versions.get(2), directory, value -> {
                                }
                        )
                ).key()
        );
        assertNoFiles();
        assertThrows(IOException.class, () -> new VersionCatalog(URI.create(base + "/missing"), LONG).versions());
    }

    @Test
    void stopsStalledDownload() throws Exception {
        stallDownload();
        var version = catalog(LONG).versions().get(1);
        VersionCatalog catalog = catalog(Duration.ofMillis(500));
        assertTimeoutPreemptively(
                LONG, () -> assertEquals(
                        "error.download.timeout", assertThrows(
                                UserException.class,
                                () -> catalog.download(
                                        version, directory, value -> {
                                        }
                                )
                        ).key()
                )
        );
        assertNoFiles();
    }

    @Test
    void stopsWaitingForAnswer() {
        http.createContext(
                "/silent", exchange -> {
                    awaitEnd();
                    exchange.close();
                }
        );
        VersionCatalog catalog = new VersionCatalog(URI.create(base + "/silent"), Duration.ofMillis(500));
        assertTimeoutPreemptively(
                LONG, () -> assertEquals(
                        "error.download.timeout",
                        assertThrows(UserException.class, catalog::versions).key()
                )
        );
    }

    @Test
    void slowDownloadMayTakeLongerThanStallTimeout() throws Exception {
        http.removeContext("/jar");
        http.createContext(
                "/jar", exchange -> {
                    exchange.sendResponseHeaders(200, JAR.length);
                    for (byte value : JAR) {
                        exchange.getResponseBody().write(value);
                        exchange.getResponseBody().flush();
                        try {
                            Thread.sleep(200);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }
                    }
                    exchange.close();
                }
        );
        var version = catalog(LONG).versions().get(1);
        Duration stallTimeout = Duration.ofSeconds(2);
        long start = System.nanoTime();
        var download = catalog(stallTimeout).download(
                version, directory, value -> {
                }
        );
        assertTrue(System.nanoTime() - start > stallTimeout.toNanos());
        assertArrayEquals(JAR, Files.readAllBytes(download.jar()));
    }

    @Test
    void reportsMissingConnection() {
        VersionCatalog catalog = catalog(LONG);
        http.stop(0);
        assertEquals("error.download.connection", assertThrows(UserException.class, catalog::versions).key());
    }

    @Test
    void reportsLostConnection() throws Exception {
        http.removeContext("/jar");
        http.createContext(
                "/jar", exchange -> {
                    exchange.sendResponseHeaders(200, JAR.length);
                    exchange.getResponseBody().write(JAR, 0, 5);
                    exchange.getResponseBody().flush();
                    // The server closes the connection, because the content is incomplete.
                    throw new IOException("lost");
                }
        );
        VersionCatalog catalog = catalog(LONG);
        var version = catalog.versions().get(1);
        assertEquals(
                "error.download.connection", assertThrows(
                        UserException.class,
                        () -> catalog.download(
                                version, directory, value -> {
                                }
                        )
                ).key()
        );
        assertNoFiles();
    }

    @Test
    void cancelsStalledDownload() throws Exception {
        stallDownload();
        VersionCatalog catalog = catalog(LONG);
        var version = catalog.versions().get(1);
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch stopped = new CountDownLatch(1);
        AtomicReference<Exception> error = new AtomicReference<>();
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            // The dialog cancels its work in the same way.
            Future<?> work = executor.submit(() -> {
                try {
                    catalog.download(version, directory, value -> started.countDown());
                } catch (Exception e) {
                    error.set(e);
                } finally {
                    stopped.countDown();
                }
            });
            assertTrue(started.await(10, TimeUnit.SECONDS));
            assertTrue(Files.exists(directory.resolve("server.jar.tmp")));
            work.cancel(true);
            assertTrue(stopped.await(10, TimeUnit.SECONDS));
        } finally {
            executor.shutdownNow();
        }
        // An interrupt can also arrive while the received data is written.
        assertTrue(
                error.get() instanceof InterruptedException
                        || error.get() instanceof ClosedByInterruptException, () -> "Unexpected: " + error.get()
        );
        assertNoFiles();
    }
}
