package io.github.justedlev.spawnkeeper.server;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

/**
 * Imitates the console of a Minecraft server. It is packed into a jar and run as a separate process.
 */
public class FakeServer {

    public static void main(String[] args) throws IOException {
        System.out.println("[12:00:00] [main/INFO]: Starting минкрафт");
        System.out.println("[12:00:01] [Server thread/INFO]: Done (1.234s)! For help, type \"help\"");
        BufferedReader input = new BufferedReader(new InputStreamReader(System.in));
        boolean saves = true;
        String line;
        while ((line = input.readLine()) != null) {
            if (line.equals("stop")) {
                return;
            } else if (line.equals("crash")) {
                System.exit(3);
            } else if (line.equals("ignore saves")) {
                saves = false;
            } else if (line.equals("save-all flush") && !saves) {
                continue;
            } else if (line.equals("save-all flush")) {
                System.out.println("[12:00:02] [Server thread/INFO]: Saved the game");
            } else {
                System.out.println("[12:00:02] [Server thread/INFO]: " + line);
            }
        }
    }

    public static Path createJar(Path directory) throws IOException {
        return createJar(directory, "");
    }

    /**
     * Creates a server that has the same mark as a downloaded Folia server.
     */
    public static Path createFoliaJar(Path directory) throws IOException {
        return createJar(directory, "204f5e32\t26.3\t26.3/folia-26.3.jar");
    }

    private static Path createJar(Path directory, String versions) throws IOException {
        Manifest manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        manifest.getMainAttributes().put(Attributes.Name.MAIN_CLASS, FakeServer.class.getName());
        Path jar = directory.resolve("my server.jar");
        String entry = FakeServer.class.getName().replace('.', '/') + ".class";
        try (
                OutputStream file = Files.newOutputStream(jar);
                JarOutputStream output = new JarOutputStream(file, manifest);
                var source = FakeServer.class.getClassLoader().getResourceAsStream(entry)
        ) {
            output.putNextEntry(new JarEntry(entry));
            source.transferTo(output);
            if (!versions.isEmpty()) {
                output.putNextEntry(new JarEntry("META-INF/versions.list"));
                output.write(versions.getBytes(StandardCharsets.UTF_8));
            }
        }
        return jar;
    }
}
