package spawnkeeper.mods.catalog;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import spawnkeeper.UserException;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Properties;
import java.util.Set;
import java.util.jar.Attributes;
import java.util.jar.JarFile;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;

/** The Fabric server that mods must fit. It is read from the server's files, without running them. */
public record ModTarget(String gameVersion) {

    static final String LOADER = "fabric";

    private static final Pattern VERSION = Pattern.compile("[\\w.+-][\\w.+ -]{0,63}");
    private static final Pattern INTERMEDIARY = Pattern.compile("net/fabricmc/intermediary/([^/]+)/");
    private static final int MAX_ENTRY = 1024 * 1024;

    /** Fails instead of guessing when the loader or the Minecraft version is not certain. */
    public static ModTarget detect(Path jar) throws IOException, UserException {
        if (!Files.isRegularFile(jar)) {
            throw new UserException("error.jar.missing", jar);
        }
        Set<String> versions = new LinkedHashSet<>();
        try (JarFile file = new JarFile(jar.toFile(), false)) {
            Attributes manifest = file.getManifest() == null ? new Attributes() : file.getManifest().getMainAttributes();
            String main = manifest.getValue(Attributes.Name.MAIN_CLASS);
            if ("net.fabricmc.installer.ServerLauncher".equals(main)) {
                // The launcher from the Fabric website, which downloads the Minecraft server itself.
                versions.add(properties(read(file, "install.properties")).getProperty("game-version", ""));
            } else if (main != null && main.startsWith("net.fabricmc.loader.") && main.endsWith(".FabricServerLauncher")) {
                // Created by the Fabric installer, next to the original Minecraft server.
                Matcher library = INTERMEDIARY.matcher(manifest.getOrDefault(Attributes.Name.CLASS_PATH, "").toString());
                // Versions without obfuscation do not need this library, and may use a placeholder.
                if (library.find() && !library.group(1).equals("0.0.0")) {
                    versions.add(library.group(1));
                }
                String original = minecraftVersion(jar.toAbsolutePath().getParent());
                if (original != null) {
                    versions.add(original);
                }
            } else {
                throw new UserException("error.mods.not-fabric");
            }
        } catch (ZipException e) {
            throw new UserException("error.mods.not-fabric");
        }
        String version = versions.size() == 1 ? versions.iterator().next() : "";
        if (!VERSION.matcher(version).matches()) {
            throw new UserException("error.mods.unknown-version");
        }
        return new ModTarget(version);
    }

    private static String minecraftVersion(Path directory) throws IOException {
        Path settings = directory.resolve("fabric-server-launcher.properties");
        String name = Files.isRegularFile(settings)
                ? properties(Files.readString(settings)).getProperty("serverJar", "server.jar") : "server.jar";
        // Unlike Path, File accepts any text, also characters that the system does not allow in names.
        File original = new File(name).isAbsolute() ? new File(name) : new File(directory.toFile(), name);
        if (!original.isFile()) {
            return null;
        }
        try (JarFile file = new JarFile(original, false)) {
            String json = read(file, "version.json");
            if (json.isEmpty()) {
                return null;
            }
            // Some versions write the id as "1.14 / 5dac5567e13e46bdb0c1d90aa8d8b3f7".
            return new ObjectMapper().readTree(json).path("id").asText().split(" / ")[0];
        } catch (ZipException | JsonProcessingException e) {
            return "";
        }
    }

    private static String read(JarFile file, String name) throws IOException {
        ZipEntry entry = file.getEntry(name);
        if (entry == null) {
            return "";
        }
        try (InputStream input = file.getInputStream(entry)) {
            return new String(input.readNBytes(MAX_ENTRY), StandardCharsets.UTF_8);
        }
    }

    private static Properties properties(String text) throws IOException {
        Properties properties = new Properties();
        try {
            properties.load(new StringReader(text));
        } catch (IllegalArgumentException e) {
            throw new IOException(e.getMessage(), e);
        }
        return properties;
    }

}
