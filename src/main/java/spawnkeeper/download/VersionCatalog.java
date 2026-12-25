package spawnkeeper.download;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import spawnkeeper.UserException;

import javax.net.ssl.SSLException;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Flow;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.DoubleConsumer;

/** Downloads official servers listed in Mojang's version manifest. */
public final class VersionCatalog {

    private static final URI MANIFEST =
            URI.create("https://piston-meta.mojang.com/mc/game/version_manifest_v2.json");
    private static final Duration STALL_TIMEOUT = Duration.ofSeconds(30);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    public record Version(String id, boolean release, URI details) {
    }

    /** @param javaVersion major Java version the server needs, or 0 if unknown */
    public record Download(Path jar, int javaVersion) {
    }

    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();
    private final URI manifest;
    private final Duration stallTimeout;

    public VersionCatalog() {
        this(MANIFEST, STALL_TIMEOUT);
    }

    /** @param stallTimeout how long to wait for more data; the total time of a download is not limited */
    VersionCatalog(URI manifest, Duration stallTimeout) {
        this.manifest = manifest;
        this.stallTimeout = stallTimeout;
    }

    /** Returns all versions, newest first. */
    public List<Version> versions() throws IOException, InterruptedException, UserException {
        List<Version> versions = new ArrayList<>();
        for (JsonNode node : json(manifest).path("versions")) {
            versions.add(new Version(node.path("id").asText(), node.path("type").asText().equals("release"),
                    URI.create(node.path("url").asText())));
        }
        return versions;
    }

    /** Downloads the server to {@code server.jar} in the given directory and verifies its checksum. */
    public Download download(Version version, Path directory, DoubleConsumer progress)
            throws IOException, InterruptedException, UserException {
        JsonNode details = json(version.details());
        JsonNode server = details.path("downloads").path("server");
        if (server.isMissingNode()) {
            throw new UserException("error.download.no-server", version.id());
        }
        Files.createDirectories(directory);
        Path target = directory.resolve("server.jar");
        Path temporary = directory.resolve("server.jar.tmp");
        try {
            String checksum = fetch(URI.create(server.path("url").asText()), temporary,
                    server.path("size").asLong(), progress);
            if (!checksum.equalsIgnoreCase(server.path("sha1").asText())) {
                throw new UserException("error.download.checksum");
            }
            Files.move(temporary, target);
        } finally {
            Files.deleteIfExists(temporary);
        }
        return new Download(target, details.path("javaVersion").path("majorVersion").asInt(0));
    }

    private String fetch(URI uri, Path target, long size, DoubleConsumer progress)
            throws IOException, InterruptedException, UserException {
        MessageDigest digest = sha1();
        try (Body body = open(uri); OutputStream output = Files.newOutputStream(target)) {
            long received = 0;
            byte[] chunk;
            while ((chunk = body.next()) != null) {
                output.write(chunk);
                digest.update(chunk);
                received += chunk.length;
                if (size > 0) {
                    progress.accept(Math.min(1.0, (double) received / size));
                }
            }
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private JsonNode json(URI uri) throws IOException, InterruptedException, UserException {
        ByteArrayOutputStream content = new ByteArrayOutputStream();
        try (Body body = open(uri)) {
            byte[] chunk;
            while ((chunk = body.next()) != null) {
                content.write(chunk);
            }
        }
        return MAPPER.readTree(content.toByteArray());
    }

    private Body open(URI uri) throws IOException, InterruptedException, UserException {
        // HttpRequest.timeout is not used, because since Java 26 it limits the total time of the download.
        CompletableFuture<HttpResponse<Flow.Publisher<List<ByteBuffer>>>> request = client.sendAsync(
                HttpRequest.newBuilder(uri).build(), HttpResponse.BodyHandlers.ofPublisher());
        HttpResponse<Flow.Publisher<List<ByteBuffer>>> response;
        try {
            response = request.get(stallTimeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            throw failure("error.download.timeout", e);
        } catch (ExecutionException e) {
            throw networkFailure(e.getCause());
        } finally {
            // Has no effect on a request that has been answered.
            request.cancel(true);
        }
        Body body = new Body(stallTimeout);
        response.body().subscribe(body);
        if (response.statusCode() != 200) {
            body.close();
            throw new IOException("HTTP " + response.statusCode() + ": " + uri);
        }
        return body;
    }

    /** Returns the exception to throw for an error of the HTTP client. */
    private static UserException networkFailure(Throwable error) throws IOException {
        if (error instanceof HttpTimeoutException) {
            return failure("error.download.timeout", error);
        }
        // A rejected certificate is not a connection problem, so checking the connection would not help.
        if (error instanceof IOException && !(error instanceof SSLException)) {
            return failure("error.download.connection", error);
        }
        throw error instanceof IOException io ? io : new IOException(error);
    }

    private static UserException failure(String key, Throwable cause) {
        UserException failure = new UserException(key);
        failure.initCause(cause);
        return failure;
    }

    private static MessageDigest sha1() {
        try {
            // SHA-1 is the only checksum the manifest provides.
            return MessageDigest.getInstance("SHA-1");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * The content of a response, read by one thread. The stream of the HTTP client is not used, because it has no time
     * limit for a single read and ignores interrupts in Java 17.
     */
    private static final class Body implements Flow.Subscriber<List<ByteBuffer>>, AutoCloseable {

        /** Without data, this is the end of the content or, with an error, a failure. */
        private record Event(byte[] data, Throwable error) {
        }

        private final BlockingQueue<Event> events = new LinkedBlockingQueue<>();
        private final Duration stallTimeout;
        private Flow.Subscription subscription;
        private boolean closed;

        Body(Duration stallTimeout) {
            this.stallTimeout = stallTimeout;
        }

        /** Returns the next part of the content, or null at the end. */
        byte[] next() throws IOException, InterruptedException, UserException {
            Event event = events.poll(stallTimeout.toMillis(), TimeUnit.MILLISECONDS);
            if (event == null) {
                throw new UserException("error.download.timeout");
            }
            if (event.error() != null) {
                throw networkFailure(event.error());
            }
            if (event.data() != null) {
                // One part at a time, so a slow disk does not fill the memory.
                request();
            }
            return event.data();
        }

        private synchronized void request() {
            subscription.request(1);
        }

        @Override
        public synchronized void onSubscribe(Flow.Subscription subscription) {
            this.subscription = subscription;
            if (closed) {
                subscription.cancel();
            } else {
                subscription.request(1);
            }
        }

        @Override
        public void onNext(List<ByteBuffer> buffers) {
            ByteBuffer data = ByteBuffer.allocate(buffers.stream().mapToInt(ByteBuffer::remaining).sum());
            buffers.forEach(data::put);
            events.add(new Event(data.array(), null));
        }

        @Override
        public void onError(Throwable error) {
            events.add(new Event(null, error));
        }

        @Override
        public void onComplete() {
            events.add(new Event(null, null));
        }

        /** Stops the transfer if it has not finished. */
        @Override
        public synchronized void close() {
            closed = true;
            if (subscription != null) {
                subscription.cancel();
            }
        }

    }

}
