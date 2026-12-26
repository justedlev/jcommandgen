package io.github.justedlev.spawnkeeper.download;

import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A local web server with fixed answers. Like Paper, it only accepts requests that name the application.
 */
public final class FakeService implements AutoCloseable {

    private final HttpServer http;
    private final Map<String, byte[]> answers = new ConcurrentHashMap<>();
    private final Map<String, String> received = new ConcurrentHashMap<>();

    public FakeService() throws IOException {
        http = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        http.createContext(
                "/", exchange -> {
                    String path = exchange.getRequestURI().getRawPath();
                    received.put(path, new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                    byte[] answer = answers.get(path);
                    if (!"spawnkeeper (https://github.com/justedlev/spawnkeeper)"
                            .equals(exchange.getRequestHeaders().getFirst("User-Agent"))) {
                        exchange.sendResponseHeaders(403, -1);
                    } else if (answer == null) {
                        exchange.sendResponseHeaders(404, -1);
                    } else {
                        exchange.sendResponseHeaders(200, answer.length);
                        exchange.getResponseBody().write(answer);
                    }
                    exchange.close();
                }
        );
        http.start();
    }

    public URI uri() {
        return URI.create("http://" + http.getAddress().getAddress().getHostAddress() + ":"
                + http.getAddress().getPort() + "/");
    }

    public void serve(String path, byte[] answer) {
        answers.put(path, answer);
    }

    /**
     * Serves JSON with single quotes, where {@code B/} stands for the address of this server.
     */
    public void serve(String path, String json) {
        serve(path, json.replace('\'', '"').replace("B/", uri().toString()).getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Returns the content that was sent to the path, or null if it was not requested.
     */
    String received(String path) {
        return received.get(path);
    }

    Set<String> requests() {
        return received.keySet();
    }

    @Override
    public void close() {
        http.stop(0);
    }
}
