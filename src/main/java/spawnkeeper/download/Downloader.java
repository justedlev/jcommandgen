package spawnkeeper.download;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import spawnkeeper.UserException;

import javax.net.ssl.SSLException;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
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

/** Requests to the services that provide servers. A request fails when no data arrives for some time. */
final class Downloader {

    static final Duration STALL_TIMEOUT = Duration.ofSeconds(30);

    /** Paper rejects requests that do not name the application and a way to contact its authors. */
    static final String USER_AGENT = "spawnkeeper (https://github.com/justedlev/spawnkeeper)";

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    /** Decides whether a downloaded file is complete and is the expected one. */
    interface Check {
        boolean passes(Path file) throws IOException;
    }

    private final Duration stallTimeout;

    /** @param stallTimeout how long to wait for more data; the total time of a download is not limited */
    Downloader(Duration stallTimeout) {
        this.stallTimeout = stallTimeout;
    }

    JsonNode json(URI uri) throws IOException, InterruptedException, UserException {
        return json(HttpRequest.newBuilder(uri));
    }

    JsonNode post(URI uri, JsonNode content) throws IOException, InterruptedException, UserException {
        return json(HttpRequest.newBuilder(uri).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(content.toString())));
    }

    /**
     * Downloads a server to {@code server.jar} in the given directory. The file appears there only if it passes the
     * check.
     *
     * @param size expected size for the progress, or 0 if unknown
     */
    Path server(URI uri, Path directory, long size, Check check, DoubleConsumer progress)
            throws IOException, InterruptedException, UserException {
        Files.createDirectories(directory);
        Path target = directory.resolve("server.jar");
        Path temporary = directory.resolve("server.jar.tmp");
        try {
            fetch(uri, temporary, size, progress);
            if (!check.passes(temporary)) {
                throw new UserException("error.download.checksum");
            }
            Files.move(temporary, target);
        } finally {
            Files.deleteIfExists(temporary);
        }
        return target;
    }

    static Check checksum(String algorithm, String expected) {
        return file -> {
            MessageDigest digest;
            try {
                digest = MessageDigest.getInstance(algorithm);
            } catch (NoSuchAlgorithmException e) {
                throw new IllegalStateException(e);
            }
            try (InputStream input = Files.newInputStream(file)) {
                byte[] buffer = new byte[64 * 1024];
                int count;
                while ((count = input.read(buffer)) > 0) {
                    digest.update(buffer, 0, count);
                }
            }
            return HexFormat.of().formatHex(digest.digest()).equalsIgnoreCase(expected);
        };
    }

    /** Encodes one part of a path, such as a version that contains spaces. */
    static String encode(String part) {
        return URLEncoder.encode(part, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private void fetch(URI uri, Path target, long size, DoubleConsumer progress)
            throws IOException, InterruptedException, UserException {
        try (Body body = open(HttpRequest.newBuilder(uri)); OutputStream output = Files.newOutputStream(target)) {
            long received = 0;
            byte[] chunk;
            while ((chunk = body.next()) != null) {
                output.write(chunk);
                received += chunk.length;
                if (size > 0) {
                    progress.accept(Math.min(1.0, (double) received / size));
                }
            }
        }
    }

    private JsonNode json(HttpRequest.Builder request) throws IOException, InterruptedException, UserException {
        ByteArrayOutputStream content = new ByteArrayOutputStream();
        try (Body body = open(request)) {
            byte[] chunk;
            while ((chunk = body.next()) != null) {
                content.write(chunk);
            }
        }
        return MAPPER.readTree(content.toByteArray());
    }

    private Body open(HttpRequest.Builder builder) throws IOException, InterruptedException, UserException {
        HttpRequest httpRequest = builder.header("User-Agent", USER_AGENT).build();
        // HttpRequest.timeout is not used, because since Java 26 it limits the total time of the download.
        CompletableFuture<HttpResponse<Flow.Publisher<List<ByteBuffer>>>> request = CLIENT.sendAsync(
                httpRequest, HttpResponse.BodyHandlers.ofPublisher());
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
            throw new IOException("HTTP " + response.statusCode() + ": " + httpRequest.uri());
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
