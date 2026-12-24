package spawnkeeper.files;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import spawnkeeper.model.ServerProfile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/** Saves the application data as JSON files in one directory. */
public final class AppStorage {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String SERVERS = "servers.json";
    private static final String SETTINGS = "settings.json";

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Settings(String language) {
    }

    private final Path directory;

    public AppStorage(Path directory) {
        this.directory = directory;
    }

    public static AppStorage inUserHome() {
        return new AppStorage(Path.of(System.getProperty("user.home"), ".spawnkeeper"));
    }

    public List<ServerProfile> loadServers() throws IOException {
        Path file = directory.resolve(SERVERS);
        return Files.exists(file) ? MAPPER.readValue(file.toFile(), new TypeReference<>() {
        }) : List.of();
    }

    public void saveServers(List<ServerProfile> servers) throws IOException {
        write(SERVERS, servers);
    }

    public Settings loadSettings() throws IOException {
        Path file = directory.resolve(SETTINGS);
        return Files.exists(file)
                ? MAPPER.readValue(file.toFile(), Settings.class)
                : new Settings(Locale.getDefault().getLanguage().equals("ru") ? "ru" : "en");
    }

    public void saveSettings(Settings settings) throws IOException {
        write(SETTINGS, settings);
    }

    private void write(String name, Object value) throws IOException {
        SafeFiles.write(directory.resolve(name),
                MAPPER.writerWithDefaultPrettyPrinter().writeValueAsBytes(value));
    }

}
