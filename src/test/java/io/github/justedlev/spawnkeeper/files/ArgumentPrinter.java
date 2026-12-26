package io.github.justedlev.spawnkeeper.files;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

/**
 * Prints the {@code printed} property and its arguments. It is packed into a jar and run by a start script.
 */
public class ArgumentPrinter {

    public static void main(String[] args) {
        System.out.println("[" + System.getProperty("printed") + "]");
        for (String argument : args) {
            System.out.println("[" + argument + "]");
        }
    }

    static Path createJar(Path directory) throws IOException {
        Manifest manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        manifest.getMainAttributes().put(Attributes.Name.MAIN_CLASS, ArgumentPrinter.class.getName());
        Path jar = directory.resolve("printer.jar");
        String entry = ArgumentPrinter.class.getName().replace('.', '/') + ".class";
        try (
                OutputStream file = Files.newOutputStream(jar);
                JarOutputStream output = new JarOutputStream(file, manifest);
                var source = ArgumentPrinter.class.getClassLoader().getResourceAsStream(entry)
        ) {
            output.putNextEntry(new JarEntry(entry));
            source.transferTo(output);
        }
        return jar;
    }
}
