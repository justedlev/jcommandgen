package spawnkeeper.download;

import com.fasterxml.jackson.databind.JsonNode;
import spawnkeeper.UserException;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Properties;
import java.util.function.DoubleConsumer;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.zip.CRC32;
import java.util.zip.ZipException;

/**
 * Downloads Fabric servers from <a href="https://github.com/FabricMC/fabric-meta">Fabric Meta</a>. The file is a small
 * launcher, which downloads the Minecraft server and the Fabric libraries when it starts for the first time.
 */
public final class FabricCatalog implements ServerSource {

    private static final URI SERVICE = URI.create("https://meta.fabricmc.net/");

    private final URI service;
    private final VersionCatalog minecraft;
    private final Downloader downloader;

    /** @param minecraft tells which Java version the Minecraft server needs, because Fabric does not */
    public FabricCatalog(VersionCatalog minecraft) {
        this(SERVICE, minecraft, Downloader.STALL_TIMEOUT);
    }

    FabricCatalog(URI service, VersionCatalog minecraft, Duration stallTimeout) {
        this.service = service;
        this.minecraft = minecraft;
        this.downloader = new Downloader(stallTimeout);
    }

    /** Every version uses the newest stable releases of the Fabric loader and launcher. */
    @Override
    public List<Version> versions() throws IOException, InterruptedException, UserException {
        String loader = newestStable("loader");
        String launcher = newestStable("installer");
        List<Version> versions = new ArrayList<>();
        for (JsonNode node : downloader.json(service.resolve("v2/versions/game"))) {
            String id = node.path("version").asText();
            versions.add(new Version(id, node.path("stable").asBoolean(), service.resolve("v2/versions/loader/"
                    + Downloader.encode(id) + "/" + loader + "/" + launcher + "/server/jar")));
        }
        return versions;
    }

    private String newestStable(String component) throws IOException, InterruptedException, UserException {
        for (JsonNode node : downloader.json(service.resolve("v2/versions/" + component))) {
            if (node.path("stable").asBoolean()) {
                return Downloader.encode(node.path("version").asText());
            }
        }
        throw new IOException("Fabric: no stable " + component);
    }

    @Override
    public Download download(Version version, Path directory, DoubleConsumer progress)
            throws IOException, InterruptedException, UserException {
        int javaVersion = minecraft.javaVersion(version.id());
        Path jar = downloader.server(version.details(), directory, 0, file -> isLauncher(file, version.id()), progress);
        return new Download(jar, javaVersion);
    }

    /**
     * Fabric creates the file for each combination of versions and publishes no checksum for it. This only finds
     * incomplete, damaged, and wrong files.
     */
    private static boolean isLauncher(Path file, String version) throws IOException {
        Properties settings = new Properties();
        try (JarFile jar = new JarFile(file.toFile())) {
            for (JarEntry entry : Collections.list(jar.entries())) {
                byte[] content;
                try (InputStream input = jar.getInputStream(entry)) {
                    content = input.readAllBytes();
                }
                // JarFile does not compare the content with the checksum in the archive.
                CRC32 checksum = new CRC32();
                checksum.update(content);
                if (checksum.getValue() != entry.getCrc()) {
                    return false;
                }
                if (entry.getName().equals("install.properties")) {
                    settings.load(new ByteArrayInputStream(content));
                }
            }
        } catch (ZipException e) {
            return false;
        }
        return version.equals(settings.getProperty("game-version"));
    }

}
