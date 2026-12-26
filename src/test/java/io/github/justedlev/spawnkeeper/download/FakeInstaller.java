package io.github.justedlev.spawnkeeper.download;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

/**
 * Imitates the installer of Forge, NeoForge, or Quilt. It is packed into a jar and run as a separate process.
 */
public class FakeInstaller {

    /**
     * What the installer does. The name is part of its manifest.
     */
    public enum Behavior {SUCCEED, FAIL, FORGET_FILES, WAIT}

    /**
     * The folder with the argument files of Forge, relative to the server's folder.
     */
    public static final String FORGE = "libraries/net/minecraftforge/forge/1.20.1-47.4.0";
    /**
     * The same for NeoForge.
     */
    public static final String NEOFORGE = "libraries/net/neoforged/neoforge/21.1.268";

    /**
     * The folder of the Quilt loader. With it, the installer behaves like the one of Quilt.
     */
    public static final String QUILT = "libraries/org/quiltmc/quilt-loader/0.30.2";

    public static void main(String[] args) throws Exception {
        if (FakeInstaller.class.getPackage().getImplementationVersion().equals(QUILT)) {
            installQuilt(args);
            return;
        }
        if (!args[0].equals("--installServer")) {
            System.exit(2);
        }
        String version = FakeInstaller.class.getPackage().getImplementationVersion();
        Files.writeString(Path.of("installer.jar.log"), "log");
        Files.writeString(Path.of("README.txt"), "help");
        Files.createTempFile("installer", ".tmp");
        Files.createDirectories(Path.of(version));
        Files.writeString(Path.of(version, "unix_args.txt"), "");
        System.out.println("Установка");
        switch (FakeInstaller.class.getPackage().getImplementationTitle()) {
            case "SUCCEED" -> {
                Files.writeString(Path.of(version, "win_args.txt"), "");
                Files.writeString(Path.of("run.sh"), "java @user_jvm_args.txt @" + version + "/unix_args.txt \"$@\"\n");
                Files.writeString(Path.of("run.bat"), "java @user_jvm_args.txt @" + version + "/win_args.txt %*\r\n");
            }
            case "FAIL" -> {
                new IOException("Read timed out").printStackTrace();
                System.out.println("There was an error during installation");
                System.exit(1);
            }
            case "WAIT" -> waitForever();
            default -> {
            }
        }
    }

    private static void installQuilt(String[] args) throws Exception {
        if (!List.of(args).equals(List.of("install", "server", "1.21.1", "--install-dir=."))) {
            System.exit(2);
        }
        Files.createDirectories(Path.of(QUILT));
        System.out.println("Installing libraries");
        switch (FakeInstaller.class.getPackage().getImplementationTitle()) {
            case "SUCCEED" -> Files.writeString(Path.of("quilt-server-launch.jar"), "launcher");
            // Like the real installer, this one ends with the exit code 0.
            case "FAIL" -> new IOException("Read timed out").printStackTrace();
            case "WAIT" -> waitForever();
            default -> {
            }
        }
    }

    private static void waitForever() throws Exception {
        Files.writeString(Path.of("waiting"), Long.toString(ProcessHandle.current().pid()));
        Thread.sleep(600_000);
    }

    /**
     * @param version the folder that the installer creates for the argument files, or {@link #QUILT}
     */
    public static byte[] jar(Behavior behavior, String version) throws IOException {
        Manifest manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        manifest.getMainAttributes().put(Attributes.Name.MAIN_CLASS, FakeInstaller.class.getName());
        manifest.getMainAttributes().put(Attributes.Name.IMPLEMENTATION_TITLE, behavior.name());
        manifest.getMainAttributes().put(Attributes.Name.IMPLEMENTATION_VERSION, version);
        ByteArrayOutputStream content = new ByteArrayOutputStream();
        try (JarOutputStream output = new JarOutputStream(content, manifest)) {
            for (Class<?> part : List.of(FakeInstaller.class, Behavior.class)) {
                String entry = part.getName().replace('.', '/') + ".class";
                output.putNextEntry(new JarEntry(entry));
                try (var source = part.getClassLoader().getResourceAsStream(entry)) {
                    source.transferTo(output);
                }
            }
        }
        return content.toByteArray();
    }
}
