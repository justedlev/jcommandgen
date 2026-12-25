package io.github.justedlev.spawnkeeper.download;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import io.github.justedlev.spawnkeeper.Configuration;
import io.github.justedlev.spawnkeeper.UserException;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.function.DoubleConsumer;

/**
 * Downloads Paper servers from the <a href="https://docs.papermc.io/misc/downloads-service/">PaperMC downloads
 * service</a>.
 */
public final class PaperCatalog implements ServerSource {

    // The other interface of the service does not list which versions have stable builds, so it would take a request
    // for each version. Paper has about 70 versions, and the service returns up to 100 at once.
    private static final String VERSIONS = """
            {
              project(key: "paper") {
                versions(first: 100, orderBy: {direction: DESC}) {
                  nodes {
                    key
                    stable: builds(filterBy: {channels: [STABLE, RECOMMENDED]}, first: 1, orderBy: {direction: DESC}) {
                      nodes { number }
                    }
                    latest: builds(first: 1, orderBy: {direction: DESC}) {
                      nodes { number }
                    }
                  }
                }
              }
            }
            """;

    private final URI service;
    private final Downloader downloader;

    public PaperCatalog(Configuration configuration) {
        this(configuration.paper(), configuration.stallTimeout());
    }

    PaperCatalog(URI service, Duration stallTimeout) {
        this.service = service;
        this.downloader = new Downloader(stallTimeout);
    }

    /** Each version stands for its newest stable build, or for its newest build if none is stable. */
    @Override
    public List<Version> versions() throws IOException, InterruptedException, UserException {
        JsonNode answer = downloader.post(service.resolve("graphql"),
                JsonNodeFactory.instance.objectNode().put("query", VERSIONS));
        JsonNode nodes = answer.at("/data/project/versions/nodes");
        if (!nodes.isArray()) {
            // The service reports a rejected query as a successful request.
            throw new IOException("Paper: " + answer.at("/errors/0/message").asText("unknown answer"));
        }
        return nodes.valueStream().map(this::version).flatMap(Optional::stream).toList();
    }

    /** Returns nothing for a version without builds. */
    private Optional<Version> version(JsonNode node) {
        JsonNode stable = node.at("/stable/nodes/0/number");
        JsonNode build = stable.isMissingNode() ? node.at("/latest/nodes/0/number") : stable;
        if (build.isMissingNode()) {
            return Optional.empty();
        }
        String id = node.path("key").asText();
        return Optional.of(new Version(id, !stable.isMissingNode(), service.resolve(
                "v3/projects/paper/versions/" + Downloader.encode(id) + "/builds/" + build.asInt())));
    }

    @Override
    public Download download(Version version, Path directory, DoubleConsumer progress)
            throws IOException, InterruptedException, UserException {
        int javaVersion = downloader.json(version.details().resolve("../../" + Downloader.encode(version.id())))
                .at("/version/java/version/minimum").asInt(0);
        JsonNode server = downloader.json(version.details()).path("downloads").path("server:default");
        if (server.isMissingNode()) {
            throw new IOException("Paper: no server in " + version.details());
        }
        Path jar = downloader.server(URI.create(server.path("url").asText()), directory, server.path("size").asLong(),
                Downloader.checksum("SHA-256", server.at("/checksums/sha256").asText()), progress);
        return new Download(jar, javaVersion);
    }

}
