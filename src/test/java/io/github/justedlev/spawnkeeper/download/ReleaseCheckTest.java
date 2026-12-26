package io.github.justedlev.spawnkeeper.download;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Timeout(30)
class ReleaseCheckTest {

    private final AtomicInteger requests = new AtomicInteger();
    private final CountDownLatch finished = new CountDownLatch(1);
    private HttpServer http;
    private URI address;
    private volatile int status = 200;
    private volatile String answer = "[]";
    private volatile boolean stalled;
    private volatile Headers received;

    @BeforeEach
    void setUp() throws Exception {
        http = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        address = URI.create("http://" + http.getAddress().getAddress().getHostAddress() + ":"
                + http.getAddress().getPort() + "/releases");
        http.createContext(
                "/releases", exchange -> {
                    requests.incrementAndGet();
                    received = exchange.getRequestHeaders();
                    byte[] body = answer.replace('\'', '"').getBytes(StandardCharsets.UTF_8);
                    // One more byte than is sent, so the client waits for the rest.
                    exchange.sendResponseHeaders(status, stalled ? body.length + 1 : body.length);
                    exchange.getResponseBody().write(body);
                    if (stalled) {
                        exchange.getResponseBody().flush();
                        try {
                            finished.await();
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }
                    }
                    exchange.close();
                }
        );
        http.start();
    }

    @AfterEach
    void tearDown() {
        finished.countDown();
        http.stop(0);
    }

    private Optional<String> newerThan(String current) throws Exception {
        return new ReleaseCheck(address, Duration.ofSeconds(10)).newerThan(current);
    }

    private static String release(String tag) {
        // All beta versions are prereleases.
        return "{'tag_name':'" + tag + "','draft':false,'prerelease':true}";
    }

    @ParameterizedTest
    @CsvSource({"0.11.0,0.11.1", "0.11.0,0.12.0", "0.11.0,1.0.0", "0.9.0,0.10.0", "0.11.9,0.11.10"})
    void findsNewerVersion(String current, String released) throws Exception {
        answer = "[" + release("v" + released) + "]";
        assertEquals(Optional.of(released), newerThan(current));
    }

    @ParameterizedTest
    @CsvSource({"0.11.0,0.11.0", "0.11.0,0.10.1", "0.10.0,0.9.9", "1.0.0,0.99.99"})
    void ignoresEqualAndOlderVersions(String current, String released) throws Exception {
        answer = "[" + release("v" + released) + "]";
        assertEquals(Optional.empty(), newerThan(current));
    }

    @Test
    void choosesTheNewestOfAllReleases() throws Exception {
        answer = "[" + release("v0.9.2") + "," + release("v0.12.0") + "," + release("v0.10.0") + "]";
        assertEquals(Optional.of("0.12.0"), newerThan("0.9.0"));
    }

    @Test
    void ignoresDraftsAndOtherTags() throws Exception {
        answer = "[{'tag_name':'v9.0.0','draft':true}," + release("v1.0.0.15") + "," + release("v2.0.0-rc.1") + ","
                + release("nightly") + "," + release("v99999999999.0.0") + "," + release("v3.0.0/../..")
                + ",{'tag_name':null},{},7]";
        assertEquals(Optional.empty(), newerThan("0.11.0"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"[]", "{}", "{'message':'Not Found'}", "null", "''", ""})
    void findsNothingInAnswersWithoutReleases(String content) throws Exception {
        answer = content;
        assertEquals(Optional.empty(), newerThan("0.11.0"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"<html>Sign in to this network</html>", "[{'tag_name':"})
    void failsForDamagedAnswers(String content) {
        answer = content;
        assertThrows(IOException.class, () -> newerThan("0.11.0"));
    }

    @ParameterizedTest
    @ValueSource(ints = {403, 404, 500})
    void failsForErrorStatus(int code) {
        status = code;
        answer = "[" + release("v9.0.0") + "]";
        assertThrows(IOException.class, () -> newerThan("0.11.0"));
    }

    @Test
    void failsWithoutConnection() {
        http.stop(0);
        assertThrows(IOException.class, () -> newerThan("0.11.0"));
    }

    @Test
    void stopsWaitingForStalledAnswer() {
        stalled = true;
        ReleaseCheck check = new ReleaseCheck(address, Duration.ofMillis(300));
        assertThrows(IOException.class, () -> check.newerThan("0.11.0"));
    }

    @Test
    void developmentBuildsSendNothing() throws Exception {
        answer = "[" + release("v9.0.0") + "]";
        assertEquals(Optional.empty(), newerThan(null));
        assertEquals(Optional.empty(), newerThan("0.12.0-SNAPSHOT"));
        assertEquals(0, requests.get());
    }

    @Test
    void sendsNothingAboutTheUser() throws Exception {
        newerThan("0.11.0");
        assertEquals(List.of("Spawnkeeper"), received.get("User-agent"));
        // The rest belongs to the connection itself.
        assertTrue(
                List.of(
                        "Accept", "User-agent", "Host", "Connection", "Content-length", "Upgrade",
                        "Http2-settings"
                ).containsAll(received.keySet()), () -> received.keySet().toString()
        );
    }
}
