package spawnkeeper.download;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import spawnkeeper.UserException;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.function.DoubleConsumer;

/** Downloads official servers listed in Mojang's version manifest. */
public final class VersionCatalog {

    private static final URI MANIFEST =
            URI.create("https://piston-meta.mojang.com/mc/game/version_manifest_v2.json");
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

    public VersionCatalog() {
        this(MANIFEST);
    }

    VersionCatalog(URI manifest) {
        this.manifest = manifest;
    }

    /** Returns all versions, newest first. */
    public List<Version> versions() throws IOException, InterruptedException {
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
            throws IOException, InterruptedException {
        MessageDigest digest = sha1();
        try (InputStream input = get(uri, HttpResponse.BodyHandlers.ofInputStream());
             OutputStream output = Files.newOutputStream(target)) {
            byte[] buffer = new byte[64 * 1024];
            long received = 0;
            int count;
            while ((count = input.read(buffer)) >= 0) {
                output.write(buffer, 0, count);
                digest.update(buffer, 0, count);
                received += count;
                if (size > 0) {
                    progress.accept(Math.min(1.0, (double) received / size));
                }
            }
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private JsonNode json(URI uri) throws IOException, InterruptedException {
        return MAPPER.readTree(get(uri, HttpResponse.BodyHandlers.ofByteArray()));
    }

    private <T> T get(URI uri, HttpResponse.BodyHandler<T> handler) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(30)).build();
        HttpResponse<T> response = client.send(request, handler);
        if (response.statusCode() != 200) {
            throw new IOException("HTTP " + response.statusCode() + ": " + uri);
        }
        return response.body();
    }

    private static MessageDigest sha1() {
        try {
            // SHA-1 is the only checksum the manifest provides.
            return MessageDigest.getInstance("SHA-1");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

}
