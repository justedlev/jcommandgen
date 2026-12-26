package io.github.justedlev.spawnkeeper.mods.local;

import io.github.justedlev.spawnkeeper.model.ServerProfile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;

import static io.github.justedlev.spawnkeeper.mods.local.TestMods.fabricServer;
import static io.github.justedlev.spawnkeeper.mods.local.TestMods.jar;
import static io.github.justedlev.spawnkeeper.mods.local.TestMods.write;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServerSoftwareTest {

    @TempDir
    Path directory;

    @ParameterizedTest
    @CsvSource({"paper, Paper, true", "folia, Folia, false", "purpur, Purpur, true", "another, '', true"})
    void tellsServersBasedOnPaperApart(String file, String type, boolean savesOnRequest) throws Exception {
        ServerSoftware software = detect(Map.of(
                "META-INF/MANIFEST.MF", manifest("io.papermc.paperclip.Main"),
                "META-INF/versions.list", "c64fb7db\t1.21.8\t1.21.8/" + file + "-1.21.8.jar",
                "version.json", "{\"id\": \"1.21.8\"}"
        ));
        assertEquals(new ServerSoftware(type, "1.21.8"), software);
        assertEquals(savesOnRequest, software.savesOnRequest());
    }

    @Test
    void knowsOnlyVersionOfOldPaper() throws Exception {
        assertEquals(
                new ServerSoftware("", "1.16.5"), detect(Map.of(
                        "META-INF/MANIFEST.MF", manifest("io.papermc.paperclip.Paperclip"),
                        "patch.properties", "#Comment\npatch=paperMC.patch\nversion=1.16.5\n"
                ))
        );
    }

    @Test
    void detectsOfficialServerAndLoaders() throws Exception {
        assertEquals(
                new ServerSoftware("Vanilla", "1.21.8"), detect(Map.of(
                        "META-INF/MANIFEST.MF", manifest("net.minecraft.bundler.Main"),
                        "META-INF/versions.list", "2bee159e\t1.21.8\t1.21.8/server-1.21.8.jar",
                        "version.json", "{\"id\": \"1.21.8\"}"
                ))
        );
        assertEquals(
                new ServerSoftware("Fabric", "1.20.1"),
                ServerSoftware.detect(ServerProfile.create("A", fabricServer(directory, "1.20.1")))
        );
        write(directory.resolve("quilt/server.jar"), jar(Map.of("version.json", "{\"id\": \"1.20.1\"}")));
        Path quilt = write(
                directory.resolve("quilt/quilt-server-launch.jar"), jar(Map.of(
                        "META-INF/MANIFEST.MF",
                        manifest("org.quiltmc.loader.impl.launch.server.QuiltServerLauncher")
                ))
        );
        assertEquals(new ServerSoftware("Quilt", "1.20.1"), ServerSoftware.detect(ServerProfile.create("A", quilt)));
        assertEquals(
                new ServerSoftware("Forge", "1.16.5"),
                ServerSoftware.detect(ServerProfile.create("A", directory.resolve("forge-1.16.5-36.2.34.jar")))
        );
    }

    @Test
    void staysUnknown() throws Exception {
        ServerSoftware unknown = new ServerSoftware("", "");
        assertTrue(unknown.savesOnRequest());
        assertEquals(unknown, detect(Map.of("META-INF/MANIFEST.MF", manifest("com.example.Main"))));
        assertEquals(unknown, detect(Map.of("META-INF/versions.list", "damaged")));
        for (String file : new String[]{"missing.jar", "run.sh"}) {
            assertEquals(unknown, ServerSoftware.detect(ServerProfile.create("A", directory.resolve(file))));
        }
        write(directory.resolve("server.jar"), "not a zip file");
        assertEquals(unknown, ServerSoftware.detect(ServerProfile.create("A", directory.resolve("server.jar"))));
    }

    private static String manifest(String mainClass) {
        return "Manifest-Version: 1.0\r\nMain-Class: " + mainClass + "\r\n\r\n";
    }

    private ServerSoftware detect(Map<String, ?> files) throws IOException {
        return ServerSoftware.detect(ServerProfile.create("A", write(directory.resolve("server.jar"), jar(files))));
    }
}
