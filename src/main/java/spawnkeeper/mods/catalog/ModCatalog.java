package spawnkeeper.mods.catalog;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import spawnkeeper.UserException;
import spawnkeeper.mods.catalog.ModVersion.Dependency;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.LongConsumer;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Finds and downloads mods on Modrinth. Its answers are untrusted: ids, names, and addresses are checked. */
public final class ModCatalog {

    private static final URI API = URI.create("https://api.modrinth.com/v2/");
    private static final URI FILES = URI.create("https://cdn.modrinth.com/");
    /** Modrinth requires a name for the client. This one says nothing about the user or the project. */
    private static final String USER_AGENT = "minecraft-server-manager";
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9]{1,64}");
    private static final Pattern SHA512 = Pattern.compile("[0-9a-f]{128}");
    private static final int MAX_RESPONSE = 32 * 1024 * 1024;
    /** Keeps the addresses of requests with many ids short enough. */
    private static final int BATCH = 100;

    /** Releases first, then the newest. */
    private static final Comparator<ModVersion> BEST_FIRST =
            Comparator.comparing(ModVersion::release).thenComparing(ModVersion::published).reversed();

    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();
    private final URI api;
    private final URI files;

    public ModCatalog() {
        this(API, FILES);
    }

    ModCatalog(URI api, URI files) {
        this.api = api;
        this.files = files;
    }

    /** Returns the most relevant mods that run on the server, or the most popular ones for an empty query. */
    public List<ModProject> search(ModTarget target, String query)
            throws IOException, InterruptedException, UserException {
        List<List<String>> facets = List.of(List.of("project_type:mod"), List.of("categories:" + ModTarget.LOADER),
                List.of("versions:" + target.gameVersion()),
                Stream.of(ModSide.values()).filter(ModSide::worksOnServer)
                        .map(side -> "environment:" + side.id()).toList());
        JsonNode result = get("search", Map.of("query", query.trim(), "facets", MAPPER.writeValueAsString(facets),
                "index", query.isBlank() ? "downloads" : "relevance", "limit", "50"));
        List<ModProject> projects = new ArrayList<>();
        for (JsonNode node : result.path("hits")) {
            if (isId(node.path("project_id"))) {
                projects.add(project(node, "project_id"));
            }
        }
        return projects;
    }

    Map<String, ModProject> projects(Collection<String> ids) throws IOException, InterruptedException, UserException {
        Map<String, ModProject> projects = new HashMap<>();
        for (List<String> batch : batches(ids)) {
            for (JsonNode node : get("projects", Map.of("ids", MAPPER.writeValueAsString(batch)))) {
                if (isId(node.path("id"))) {
                    projects.put(node.path("id").asText(), project(node, "id"));
                }
            }
        }
        return projects;
    }

    /** Returns the versions of a mod that fit the server and can be installed, best first. */
    List<ModVersion> versions(String projectId, ModTarget target)
            throws IOException, InterruptedException, UserException {
        if (!ID.matcher(projectId).matches()) {
            throw new IOException("Invalid project id");
        }
        List<ModVersion> versions = new ArrayList<>();
        for (JsonNode node : get("project/" + projectId + "/version", Map.of(
                "loaders", MAPPER.writeValueAsString(List.of(ModTarget.LOADER)),
                "game_versions", MAPPER.writeValueAsString(List.of(target.gameVersion())),
                "include_changelog", "false"))) {
            ModVersion version = version(node);
            if (version != null && version.projectId().equals(projectId) && isInstallable(version, target)) {
                versions.add(version);
            }
        }
        versions.sort(BEST_FIRST);
        return versions;
    }

    Map<String, ModVersion> versions(Collection<String> ids) throws IOException, InterruptedException, UserException {
        Map<String, ModVersion> versions = new HashMap<>();
        for (List<String> batch : batches(ids)) {
            for (JsonNode node : get("versions", Map.of("ids", MAPPER.writeValueAsString(batch)))) {
                ModVersion version = version(node);
                if (version != null) {
                    versions.put(version.id(), version);
                }
            }
        }
        return versions;
    }

    /** Recognizes files by their SHA-512 checksums. Unknown files are missing in the result. */
    Map<String, ModVersion> identify(Collection<String> checksums)
            throws IOException, InterruptedException, UserException {
        return byChecksum("version_files", checksums, Map.of());
    }

    /** Returns the newest version for each of the given files, whether or not it is newer than the file. */
    Map<String, ModVersion> latest(Collection<String> checksums, ModTarget target, boolean onlyReleases)
            throws IOException, InterruptedException, UserException {
        Map<String, Object> options = new HashMap<>(Map.of("loaders", List.of(ModTarget.LOADER),
                "game_versions", List.of(target.gameVersion())));
        if (onlyReleases) {
            options.put("version_types", List.of("release"));
        }
        Map<String, ModVersion> versions = byChecksum("version_files/update", checksums, options);
        versions.values().removeIf(version -> !isInstallable(version, target));
        return versions;
    }

    private Map<String, ModVersion> byChecksum(String path, Collection<String> checksums, Map<String, Object> options)
            throws IOException, InterruptedException, UserException {
        Map<String, ModVersion> versions = new HashMap<>();
        if (checksums.isEmpty()) {
            return versions;
        }
        Map<String, Object> body = new LinkedHashMap<>(options);
        body.put("hashes", checksums);
        body.put("algorithm", "sha512");
        JsonNode result = json(HttpRequest.newBuilder(api.resolve(path)).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofByteArray(MAPPER.writeValueAsBytes(body))));
        for (String checksum : checksums) {
            ModVersion version = version(result.path(checksum));
            if (version != null) {
                versions.put(checksum, version);
            }
        }
        return versions;
    }

    /** Downloads a mod and verifies its checksum. The target is deleted if this fails. */
    void download(ModVersion.File file, Path target, LongConsumer onReceived)
            throws IOException, InterruptedException, UserException {
        MessageDigest digest = ModFolder.sha512();
        boolean complete = false;
        try (InputStream input = send(HttpRequest.newBuilder(file.uri()));
             OutputStream output = Files.newOutputStream(target)) {
            byte[] buffer = new byte[64 * 1024];
            long received = 0;
            int count;
            while ((count = input.read(buffer)) >= 0) {
                received += count;
                if (received > file.size()) {
                    throw new UserException("error.download.checksum");
                }
                output.write(buffer, 0, count);
                digest.update(buffer, 0, count);
                onReceived.accept(count);
            }
            if (!HexFormat.of().formatHex(digest.digest()).equals(file.sha512())) {
                throw new UserException("error.download.checksum");
            }
            complete = true;
        } finally {
            if (!complete) {
                Files.deleteIfExists(target);
            }
        }
    }

    private static boolean isInstallable(ModVersion version, ModTarget target) {
        return version.file() != null && version.fits(target);
    }

    private static List<List<String>> batches(Collection<String> ids) {
        List<String> valid = ids.stream().filter(id -> ID.matcher(id).matches()).distinct().toList();
        List<List<String>> batches = new ArrayList<>();
        for (int i = 0; i < valid.size(); i += BATCH) {
            batches.add(valid.subList(i, Math.min(i + BATCH, valid.size())));
        }
        return batches;
    }

    private static boolean isId(JsonNode node) {
        return node.isTextual() && ID.matcher(node.asText()).matches();
    }

    private static ModProject project(JsonNode node, String idField) {
        return new ModProject(node.path(idField).asText(), line(node.path("title")), line(node.path("description")),
                line(node.path("author")), node.path("downloads").asLong());
    }

    /** Titles are shown in one line, so line breaks could imitate other texts of the interface. */
    private static String line(JsonNode node) {
        return node.asText("").replaceAll("[\\p{Cntrl}\\u2028\\u2029\\u202A-\\u202E\\u2066-\\u2069]+", " ").trim();
    }

    private ModVersion version(JsonNode node) {
        if (!isId(node.path("id")) || !isId(node.path("project_id"))) {
            return null;
        }
        List<Dependency> dependencies = new ArrayList<>();
        for (JsonNode dependency : node.path("dependencies")) {
            Dependency.Type type = switch (dependency.path("dependency_type").asText()) {
                case "required" -> Dependency.Type.REQUIRED;
                case "incompatible" -> Dependency.Type.INCOMPATIBLE;
                default -> Dependency.Type.OTHER;
            };
            dependencies.add(new Dependency(id(dependency.path("project_id")), id(dependency.path("version_id")), type));
        }
        Instant published;
        try {
            published = Instant.parse(node.path("date_published").asText());
        } catch (DateTimeParseException e) {
            published = Instant.EPOCH;
        }
        return new ModVersion(node.path("id").asText(), node.path("project_id").asText(),
                line(node.path("version_number")), strings(node.path("game_versions")), strings(node.path("loaders")),
                ModSide.of(node.path("environment").asText()), node.path("version_type").asText().equals("release"),
                published, dependencies, file(node.path("files")));
    }

    private static String id(JsonNode node) {
        return isId(node) ? node.asText() : null;
    }

    private static Set<String> strings(JsonNode nodes) {
        Set<String> strings = new HashSet<>();
        nodes.forEach(node -> strings.add(node.asText()));
        return strings;
    }

    /** Returns the primary file, or the first one if none is marked, as Modrinth recommends. */
    private ModVersion.File file(JsonNode nodes) {
        JsonNode selected = nodes.path(0);
        for (JsonNode node : nodes) {
            if (node.path("primary").asBoolean()) {
                selected = node;
                break;
            }
        }
        String checksum = selected.path("hashes").path("sha512").asText().toLowerCase(Locale.ROOT);
        URI uri;
        try {
            uri = URI.create(selected.path("url").asText());
        } catch (IllegalArgumentException e) {
            return null;
        }
        boolean trusted = files.getScheme().equals(uri.getScheme()) && files.getAuthority().equals(uri.getAuthority());
        return trusted && SHA512.matcher(checksum).matches() ? new ModVersion.File(selected.path("filename").asText(),
                uri, checksum, selected.path("size").asLong()) : null;
    }

    private JsonNode get(String path, Map<String, String> parameters)
            throws IOException, InterruptedException, UserException {
        List<String> query = new ArrayList<>();
        parameters.forEach((name, value) -> query.add(name + "=" + URLEncoder.encode(value, StandardCharsets.UTF_8)));
        return json(HttpRequest.newBuilder(api.resolve(path + "?" + String.join("&", query))));
    }

    private JsonNode json(HttpRequest.Builder request) throws IOException, InterruptedException, UserException {
        try (InputStream input = send(request)) {
            byte[] content = input.readNBytes(MAX_RESPONSE + 1);
            if (content.length > MAX_RESPONSE) {
                throw new IOException("The answer is too long");
            }
            return MAPPER.readTree(content);
        }
    }

    private InputStream send(HttpRequest.Builder builder) throws IOException, InterruptedException, UserException {
        HttpRequest request = builder.header("User-Agent", USER_AGENT).timeout(Duration.ofSeconds(30)).build();
        HttpResponse<InputStream> response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
        if (response.statusCode() != 200) {
            response.body().close();
            if (response.statusCode() == 429) {
                throw new UserException("error.mods.limit");
            }
            throw new IOException("HTTP " + response.statusCode() + ": " + request.uri().getHost());
        }
        return response.body();
    }

}
