package io.github.justedlev.spawnkeeper.mods.local;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.justedlev.spawnkeeper.files.ForgeFiles;
import io.github.justedlev.spawnkeeper.model.ServerProfile;
import io.vavr.control.Try;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.jar.Attributes;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipFile;

/** Reads which game and mod loader a server runs. What is not certain stays unknown. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class ServerSetup {

    private static final Pattern FORGE_JAR = Pattern.compile("forge-(\\d[\\w.]*)-\\d[\\w.-]*\\.jar");
    private static final Pattern FORGE_LIBRARY = Pattern.compile("(\\d[\\w.]*)-\\d.*");
    /** Forge adds the date of its own files to the version. */
    private static final Pattern FORGE_DATE = Pattern.compile("-\\d{8}\\.\\d{6}$");

    /**
     * NeoForge 21.1.77 is for Minecraft 1.21.1, and 26.1.0.5 is for 26.1. Test versions for snapshots do not match,
     * because their names are not documented.
     *
     * @see <a href="https://docs.neoforged.net/docs/gettingstarted/versioning">NeoForge versioning</a>
     */
    private static final Pattern NEOFORGE_VERSION = Pattern.compile(
            "(?:(?<old>2[01]\\.\\d+)|(?<full>(?:2[6-9]|[3-9]\\d)\\.\\d+\\.\\d+))\\.\\d+(?:-beta)?");

    public static GameSetup detect(ServerProfile profile) {
        GameSetup setup = fromJar(profile);
        // An official server in a folder with files of Forge still ignores mods.
        return setup.loader() == Loader.UNKNOWN
                ? fromRunScript(profile).or(fromLibraries(profile.directoryPath())).or(setup) : setup;
    }

    /**
     * Like {@link #detect}, but uses only what the chosen server file itself tells. Other files in the folder can
     * belong to a server that is not started.
     */
    public static GameSetup detectCertain(ServerProfile profile) {
        return ForgeFiles.isRunScript(profile.jarName()) ? fromRunScript(profile) : fromJar(profile);
    }

    /** After an update, only the run script tells which of the versions in the libraries is installed. */
    private static GameSetup fromRunScript(ServerProfile profile) {
        Optional<String> installed = Try.of(
                        () -> ForgeFiles.installedVersion(profile.directoryPath(), profile.jarName()))
                .recover(IOException.class, e -> Optional.empty()).get();
        return installed.map(ServerSetup::fromInstalledVersion).orElse(GameSetup.UNKNOWN);
    }

    private static GameSetup fromInstalledVersion(String installed) {
        String version = installed.substring(installed.lastIndexOf('/') + 1);
        return installed.contains("/neoforge/")
                ? new GameSetup(Loader.NEOFORGE, neoForgeGameVersion(version)) : forge(version);
    }

    /** NeoForge for Minecraft 1.20.1 is also called {@code forge}, and still runs mods for Forge. */
    private static GameSetup forge(String version) {
        Matcher matcher = FORGE_LIBRARY.matcher(version);
        return new GameSetup(Loader.FORGE, matcher.matches() ? matcher.group(1) : "");
    }

    private static String neoForgeGameVersion(String version) {
        Matcher matcher = NEOFORGE_VERSION.matcher(version);
        if (!matcher.matches()) {
            return "";
        }
        String game = matcher.group("old") != null ? "1." + matcher.group("old") : matcher.group("full");
        // Minecraft leaves out a patch number of zero.
        return game.replaceFirst("^(\\d+\\.\\d+)\\.0$", "$1");
    }

    private static GameSetup fromJar(ServerProfile profile) {
        Matcher forge = FORGE_JAR.matcher(profile.jarName());
        if (forge.matches()) {
            return new GameSetup(Loader.FORGE, forge.group(1));
        }
        try (ZipFile jar = new ZipFile(profile.jarPath().toFile())) {
            Optional<byte[]> install = Archives.read(jar, "install.properties");
            if (install.isPresent()) {
                Properties properties = load(install.get());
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
        Optional<byte[]> version = Archives.read(jar, "version.json");
        return version.isEmpty() ? "" : new ObjectMapper().readTree(version.get()).path("id").asText();
    }

    private static Properties load(byte[] content) throws IOException {
        Properties properties = new Properties();
        properties.load(new ByteArrayInputStream(content));
        return properties;
    }

    private static GameSetup fromLibraries(Path directory) {
        Path libraries = directory.resolve("libraries/net");
        List<String> forge = children(libraries.resolve("minecraftforge/forge"));
        List<String> earlyNeoForge = children(libraries.resolve("neoforged/forge"));
        List<String> neoForge = children(libraries.resolve("neoforged/neoforge"));
        // After an update, the files of the previous version can still be there.
        if (forge.size() + earlyNeoForge.size() + neoForge.size() != 1) {
            return GameSetup.UNKNOWN;
        }
        if (neoForge.isEmpty()) {
            return forge(forge.isEmpty() ? earlyNeoForge.get(0) : forge.get(0));
        }
        List<String> versions = children(libraries.resolve("minecraft/server")).stream()
                .map(name -> FORGE_DATE.matcher(name).replaceFirst("")).distinct().toList();
        return new GameSetup(Loader.NEOFORGE, versions.size() == 1 ? versions.get(0) : "");
    }

    private static List<String> children(Path directory) {
        if (!Files.isDirectory(directory)) {
            return List.of();
        }
        return Try.withResources(() -> Files.list(directory))
                .of(files -> files.filter(Files::isDirectory).map(file -> file.getFileName().toString()).toList())
                .recover(IOException.class, e -> List.of()).get();
    }

}
