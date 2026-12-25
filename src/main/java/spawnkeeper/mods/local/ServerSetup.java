package spawnkeeper.mods.local;

import com.fasterxml.jackson.databind.ObjectMapper;
import spawnkeeper.model.ServerProfile;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;
import java.util.jar.Attributes;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipFile;

/** Reads which game and mod loader a server runs. What is not certain stays unknown. */
public final class ServerSetup {

    private static final Pattern FORGE_JAR = Pattern.compile("forge-(\\d[\\w.]*)-\\d[\\w.-]*\\.jar");
    private static final Pattern FORGE_LIBRARY = Pattern.compile("(\\d[\\w.]*)-\\d.*");
    /** Forge adds the date of its own files to the version. */
    private static final Pattern FORGE_DATE = Pattern.compile("-\\d{8}\\.\\d{6}$");

    private ServerSetup() {
    }

    public static GameSetup detect(ServerProfile profile) {
        GameSetup setup = fromJar(profile);
        // An official server in a folder with files of Forge still ignores mods.
        return setup.loader() == Loader.UNKNOWN ? fromLibraries(profile.directoryPath()).or(setup) : setup;
    }

    private static GameSetup fromJar(ServerProfile profile) {
        Matcher forge = FORGE_JAR.matcher(profile.jarName());
        if (forge.matches()) {
            return new GameSetup(Loader.FORGE, forge.group(1));
        }
        try (ZipFile jar = new ZipFile(profile.jarPath().toFile())) {
            byte[] install = Archives.read(jar, "install.properties");
            if (install != null) {
                Properties properties = load(install);
                if (properties.containsKey("fabric-loader-version")) {
                    return new GameSetup(Loader.FABRIC, properties.getProperty("game-version", "").trim());
                }
            }
            String mainClass = Archives.manifestValue(jar, Attributes.Name.MAIN_CLASS);
            if (mainClass.startsWith("net.fabricmc.loader.")) {
                return new GameSetup(Loader.FABRIC, fabricGameVersion(profile.directoryPath()));
            }
            return new GameSetup(mainClass.startsWith("net.minecraft.") ? Loader.NONE : Loader.UNKNOWN,
                    gameVersion(jar));
        } catch (IOException | IllegalArgumentException e) {
            return GameSetup.UNKNOWN;
        }
    }

    /** The Fabric installer can also create a server that starts the official one from another file. */
    private static String fabricGameVersion(Path directory) {
        Path settings = directory.resolve("fabric-server-launcher.properties");
        try {
            String name = "server.jar";
            if (Files.isRegularFile(settings)) {
                try (InputStream input = Files.newInputStream(settings)) {
                    name = load(Archives.read(input)).getProperty("serverJar", name);
                }
            }
            try (ZipFile jar = new ZipFile(directory.resolve(name).toFile())) {
                return gameVersion(jar);
            }
        } catch (IOException | IllegalArgumentException e) {
            return "";
        }
    }

    /** Servers from Minecraft 1.14 on contain their version. */
    private static String gameVersion(ZipFile jar) throws IOException {
        byte[] version = Archives.read(jar, "version.json");
        return version == null ? "" : new ObjectMapper().readTree(version).path("id").asText();
    }

    private static Properties load(byte[] content) throws IOException {
        Properties properties = new Properties();
        properties.load(new ByteArrayInputStream(content));
        return properties;
    }

    private static GameSetup fromLibraries(Path directory) {
        Path libraries = directory.resolve("libraries/net");
        List<String> forge = children(libraries.resolve("minecraftforge/forge"));
        // NeoForge for Minecraft 1.20.1 kept this name, and still runs mods for Forge.
        List<String> earlyNeoForge = children(libraries.resolve("neoforged/forge"));
        List<String> neoForge = children(libraries.resolve("neoforged/neoforge"));
        // After an update, the files of the previous version can still be there.
        if (forge.size() + earlyNeoForge.size() + neoForge.size() != 1) {
            return GameSetup.UNKNOWN;
        }
        if (neoForge.isEmpty()) {
            Matcher version = FORGE_LIBRARY.matcher(forge.isEmpty() ? earlyNeoForge.get(0) : forge.get(0));
            return new GameSetup(Loader.FORGE, version.matches() ? version.group(1) : "");
        }
        List<String> versions = children(libraries.resolve("minecraft/server")).stream()
                .map(name -> FORGE_DATE.matcher(name).replaceFirst("")).distinct().toList();
        return new GameSetup(Loader.NEOFORGE, versions.size() == 1 ? versions.get(0) : "");
    }

    private static List<String> children(Path directory) {
        if (!Files.isDirectory(directory)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(directory)) {
            return files.filter(Files::isDirectory).map(file -> file.getFileName().toString()).toList();
        } catch (IOException e) {
            return List.of();
        }
    }

}
