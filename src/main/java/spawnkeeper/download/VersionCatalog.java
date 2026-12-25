package spawnkeeper.download;

import com.fasterxml.jackson.databind.JsonNode;
import spawnkeeper.UserException;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleConsumer;

/** Downloads official servers listed in Mojang's version manifest. */
public final class VersionCatalog implements ServerSource {

    private static final URI MANIFEST =
            URI.create("https://piston-meta.mojang.com/mc/game/version_manifest_v2.json");

    private final URI manifest;
    private final Downloader downloader;

    public VersionCatalog() {
        this(MANIFEST, Downloader.STALL_TIMEOUT);
    }

    VersionCatalog(URI manifest, Duration stallTimeout) {
        this.manifest = manifest;
        this.downloader = new Downloader(stallTimeout);
    }

    @Override
    public List<Version> versions() throws IOException, InterruptedException, UserException {
        List<Version> versions = new ArrayList<>();
        for (JsonNode node : downloader.json(manifest).path("versions")) {
            versions.add(new Version(node.path("id").asText(), node.path("type").asText().equals("release"),
                    URI.create(node.path("url").asText())));
        }
        return versions;
    }

    @Override
    public Download download(Version version, Path directory, DoubleConsumer progress)
            throws IOException, InterruptedException, UserException {
        JsonNode details = downloader.json(version.details());
        JsonNode server = details.path("downloads").path("server");
        if (server.isMissingNode()) {
            throw new UserException("error.download.no-server", version.id());
        }
        // SHA-1 is the only checksum the manifest provides.
        Path jar = downloader.server(URI.create(server.path("url").asText()), directory, server.path("size").asLong(),
                Downloader.checksum("SHA-1", server.path("sha1").asText()), progress);
        return new Download(jar, javaVersion(details));
    }

    /** Returns the major Java version that a version of Minecraft needs, or 0 if unknown. */
    int javaVersion(String id) throws IOException, InterruptedException, UserException {
        for (Version version : versions()) {
            if (version.id().equals(id)) {
                return javaVersion(downloader.json(version.details()));
            }
        }
        return 0;
    }

    private static int javaVersion(JsonNode details) {
        return details.path("javaVersion").path("majorVersion").asInt(0);
    }

}
