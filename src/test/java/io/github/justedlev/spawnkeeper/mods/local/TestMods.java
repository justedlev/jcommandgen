package io.github.justedlev.spawnkeeper.mods.local;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Creates small mod files.
 */
final class TestMods {

    private TestMods() {
    }

    static byte[] jar(Map<String, ?> files) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            for (Map.Entry<String, ?> file : files.entrySet()) {
                zip.putNextEntry(new ZipEntry(file.getKey()));
                zip.write(file.getValue() instanceof byte[] content ? content
                        : file.getValue().toString().getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        return bytes.toByteArray();
    }

    static Path write(Path file, byte[] content) throws IOException {
        Files.createDirectories(file.getParent());
        return Files.write(file, content);
    }

    static Path write(Path file, String content) throws IOException {
        return write(file, content.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * @param rest more fields, for example {@code "environment": "*"}
     */
    static String fabricJson(String id, String version, String rest) {
        return """
                {"schemaVersion": 1, "id": "%s", "version": "%s", "name": "%s mod"%s}
                """.formatted(id, version, id, rest.isEmpty() ? "" : ", " + rest);
    }

    static Path fabric(Path folder, String id, String rest) throws IOException {
        return fabric(folder, id + ".jar", id, "1.0", rest);
    }

    static Path fabric(Path folder, String fileName, String id, String version, String rest) throws IOException {
        return write(folder.resolve(fileName), jar(Map.of("fabric.mod.json", fabricJson(id, version, rest))));
    }

    static Path forge(Path folder, String id, String toml) throws IOException {
        return write(folder.resolve(id + ".jar"), jar(Map.of("META-INF/mods.toml", toml)));
    }

    static Map<String, Object> files(Object... namesAndContents) {
        Map<String, Object> files = new LinkedHashMap<>();
        for (int i = 0; i < namesAndContents.length; i += 2) {
            files.put((String) namesAndContents[i], namesAndContents[i + 1]);
        }
        return files;
    }

    /**
     * The launcher that Fabric offers for servers.
     */
    static Path fabricServer(Path directory, String minecraft) throws IOException {
        return write(
                directory.resolve("server.jar"), jar(Map.of(
                        "install.properties",
                        "fabric-loader-version=0.15.11\ngame-version=" + minecraft
                ))
        );
    }

    static void fabricLog(Path client, String minecraft) throws IOException {
        write(
                client.resolve("logs/latest.log"),
                "[12:00:00] [main/INFO]: Loading Minecraft " + minecraft + " with Fabric Loader 0.15.11\n"
        );
    }
}
