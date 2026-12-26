package io.github.justedlev.spawnkeeper.download;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.justedlev.spawnkeeper.Configuration;
import io.github.justedlev.spawnkeeper.UserException;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

/**
 * Downloads servers of Paper and Folia from the
 * <a href="https://docs.papermc.io/misc/downloads-service/">PaperMC downloads service</a>.
 */
public final class PaperCatalog implements ServerSource {

    // The other interface of the service does not list which versions have stable builds, so it would take a request
    // for each version. Paper, the larger project, has about 70 versions, and the service returns up to 100 at once.
    private static final String VERSIONS = """
            query($project: String!) {
              project(key: $project) {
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

    /**
     * A project of PaperMC that provides servers.
     */
    public enum Project {
        PAPER("paper", "Paper"), FOLIA("folia", "Folia");

        private final String key;
        private final String title;

        Project(String key, String title) {
            this.key = key;
            this.title = title;
        }
    }

    private final Project project;
    private final URI service;
    private final Downloader downloader;

    public PaperCatalog(Project project, Configuration configuration) {
        this(project, configuration.paper(), configuration.stallTimeout());
    }

    PaperCatalog(Project project, URI service, Duration stallTimeout) {
        this.project = project;
        this.service = service;
        this.downloader = new Downloader(stallTimeout);
    }

    /**
     * Each version stands for its newest stable build, or for its newest build if none is stable.
     */
    @Override
    public List<Version> versions() throws IOException, InterruptedException, UserException {
        ObjectNode query = JsonNodeFactory.instance.objectNode().put("query", VERSIONS);
        query.putObject("variables").put("project", project.key);
        JsonNode answer = downloader.post(service.resolve("graphql"), query);
        JsonNode nodes = answer.at("/data/project/versions/nodes");
        if (!nodes.isArray()) {
            // The service reports a rejected query as a successful request.
            throw new IOException(project.title + ": " + answer.at("/errors/0/message").asText("unknown answer"));
        }
        return nodes.valueStream().map(this::version).flatMap(Optional::stream).toList();
    }

    /**
     * Returns nothing for a version without builds.
     */
    private Optional<Version> version(JsonNode node) {
        JsonNode stable = node.at("/stable/nodes/0/number");
        JsonNode build = stable.isMissingNode() ? node.at("/latest/nodes/0/number") : stable;
        if (build.isMissingNode()) {
            return Optional.empty();
        }
        String id = node.path("key").asText();
        return Optional.of(new Version(
                id, !stable.isMissingNode(), service.resolve(
                "v3/projects/" + project.key + "/versions/" + Downloader.encode(id) + "/builds/" + build.asInt())
        ));
    }

    @Override
    public Download download(Version version, Path directory, Progress progress)
            throws IOException, InterruptedException, UserException {
        int javaVersion = downloader.json(version.details().resolve("../../" + Downloader.encode(version.id())))
                .at("/version/java/version/minimum").asInt(0);
        JsonNode server = downloader.json(version.details()).path("downloads").path("server:default");
        if (server.isMissingNode()) {
            throw new IOException(project.title + ": no server in " + version.details());
        }
        Path jar = downloader.server(
                URI.create(server.path("url").asText()), directory, server.path("size").asLong(),
                Downloader.checksum("SHA-256", server.at("/checksums/sha256").asText()), progress
        );
        return new Download(jar, javaVersion);
    }
}
