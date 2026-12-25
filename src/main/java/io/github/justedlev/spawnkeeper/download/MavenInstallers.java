package io.github.justedlev.spawnkeeper.download;

import io.github.justedlev.spawnkeeper.UserException;
import io.github.justedlev.spawnkeeper.files.AppLog;
import io.github.justedlev.spawnkeeper.files.ForgeFiles;
import io.github.justedlev.spawnkeeper.files.ServerFiles;
import io.github.justedlev.spawnkeeper.server.LaunchCommand;
import org.w3c.dom.Document;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.lang.module.ModuleDescriptor;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * Finds the installers of Forge or NeoForge in a Maven repository, and runs them. An installer downloads Minecraft and
 * the libraries by itself, and creates the run scripts that {@link ForgeFiles} reads.
 */
final class MavenInstallers {

    /**
     * Compares the numbers in a version. A beta version comes before the stable one with the same numbers. The parser
     * is meant for modules, but accepts every version of this form.
     */
    static final Comparator<String> BY_NUMBER = Comparator.comparing(ModuleDescriptor.Version::parse);

    private static final String INSTALLER = "installer.jar";
    /** The installer writes this file itself, with the same content as its output. */
    private static final String INSTALLER_LOG = INSTALLER + ".log";
    private static final String OUTPUT = "installer-output.txt";
    /** The installer does not delete its temporary files, so they must not be in the folder of the system. */
    private static final String TEMPORARY = "installer-tmp";
    private static final String README = "README.txt";
    private static final int DELETION_ATTEMPTS = 20;
    private static final Duration DELETION_DELAY = Duration.ofMillis(250);
    private static final int SHOWN_LINES = 3;
    private static final int SHOWN_LENGTH = 200;

    private final Downloader downloader;
    private final URI folder;
    private final String artifact;

    /** @param group the group of the artifact as a path, such as {@code net/minecraftforge} */
    MavenInstallers(Downloader downloader, URI repository, String group, String artifact) {
        this.downloader = downloader;
        this.folder = repository.resolve(group + "/" + artifact + "/");
        this.artifact = artifact;
    }

    /** Returns all versions of the artifact in the order of the repository, which can be any. */
    List<String> versions() throws IOException, InterruptedException, UserException {
        NodeList versions = parse(downloader.content(folder.resolve("maven-metadata.xml")))
                .getElementsByTagName("version");
        return IntStream.range(0, versions.getLength())
                .mapToObj(index -> versions.item(index).getTextContent().trim()).toList();
    }

    private static Document parse(byte[] xml) throws IOException {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            // Without a document type, the file cannot refer to other files or addresses.
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            return factory.newDocumentBuilder().parse(new ByteArrayInputStream(xml));
        } catch (SAXException e) {
            throw new IOException(e);
        } catch (ParserConfigurationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Returns the address of the installer for a version. */
    URI installer(String version) {
        String encoded = Downloader.encode(version);
        return folder.resolve(encoded + "/" + artifact + "-" + encoded + "-installer.jar");
    }

    /**
     * Downloads an installer, checks it, and runs it in the given directory, which must be empty or missing. If this
     * fails or the thread is interrupted, the installer is stopped and the directory is as before.
     *
     * @param javaVersion major Java version the server needs, or 0 if unknown
     * @return the run script that starts the server on this system
     */
    Path install(URI installer, Path directory, int javaVersion, ServerSource.Progress progress)
            throws IOException, InterruptedException, UserException {
        // The installer also runs programs that can need the same Java as the server.
        int current = Runtime.version().feature();
        if (javaVersion > current) {
            throw new UserException("error.install.java", javaVersion, current);
        }
        boolean created = Files.notExists(directory);
        Files.createDirectories(directory);
        // A failure deletes everything in the folder, so nothing else may be there.
        try (Stream<Path> files = Files.list(directory)) {
            if (files.findAny().isPresent()) {
                throw new UserException("error.folder.exists", directory);
            }
        }
        boolean installed = false;
        try {
            String checksum = new String(downloader.content(URI.create(installer + ".sha256")),
                    StandardCharsets.UTF_8).trim();
            downloader.file(installer, directory.resolve(INSTALLER), 0,
                    Downloader.checksum("SHA-256", checksum), progress);
            progress.installing();
            Path script = run(directory);
            installed = true;
            return script;
        } finally {
            if (!installed) {
                discard(directory, created);
            }
        }
    }

    private static Path run(Path directory) throws IOException, InterruptedException, UserException {
        Path output = directory.resolve(OUTPUT);
        Path temporary = Files.createDirectory(directory.resolve(TEMPORARY));
        // Written to a file, because reading from a process cannot be interrupted.
        Process process = new ProcessBuilder(LaunchCommand.defaultJava(), "-Djava.awt.headless=true",
                "-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8", "-Djava.io.tmpdir=" + TEMPORARY,
                "-jar", INSTALLER, "--installServer")
                .directory(directory.toFile())
                .redirectErrorStream(true)
                .redirectOutput(output.toFile())
                .start();
        int exitCode;
        try {
            exitCode = process.waitFor();
        } finally {
            stop(process);
        }
        Path script = exitCode == 0
                ? ForgeFiles.installedServer(directory, LaunchCommand.isWindows()).orElse(null) : null;
        if (script == null) {
            AppLog.warn("The server was not installed. Exit code of the installer: " + exitCode);
            throw new UserException("error.install.failed", lastMessages(output));
        }
        // The readme explains how to start the server by hand. It would stay when the user deletes the server, because
        // files with such a name can also belong to the user.
        retry(() -> {
            for (String file : List.of(INSTALLER, INSTALLER_LOG, OUTPUT, README)) {
                Files.deleteIfExists(directory.resolve(file));
            }
            ServerFiles.discard(temporary);
            Files.delete(temporary);
        });
        return script;
    }

    /** Waits until the process has ended, because it could still create files. */
    private static void stop(Process process) {
        if (process.isAlive()) {
            process.descendants().forEach(ProcessHandle::destroyForcibly);
            process.destroyForcibly();
            process.onExit().join();
        }
    }

    private static String lastMessages(Path output) throws IOException {
        // The constructor replaces damaged characters instead of failing.
        List<String> lines = new String(Files.readAllBytes(output), StandardCharsets.UTF_8).lines()
                .filter(line -> !line.isBlank())
                // Stack traces would hide the messages.
                .filter(line -> !line.matches("\\s+at .*|\\s*\\.\\.\\. \\d+ more"))
                .map(line -> line.length() > SHOWN_LENGTH ? line.substring(0, SHOWN_LENGTH) + "..." : line).toList();
        return lines.isEmpty() ? "-" : lines.stream().skip(Math.max(0, lines.size() - SHOWN_LINES))
                .collect(Collectors.joining("\n"));
    }

    /** The reason of the failure is more useful than a problem here, so that one is only logged. */
    private static void discard(Path directory, boolean created) {
        try {
            retry(() -> {
                ServerFiles.discard(directory);
                if (created) {
                    Files.deleteIfExists(directory);
                }
            });
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException e) {
            AppLog.error(e);
        }
    }

    private interface Deletion {
        void run() throws IOException;
    }

    /** Windows can keep the files of a process in use for a moment after it has ended. */
    private static void retry(Deletion deletion) throws IOException, InterruptedException {
        for (int attempt = 1; ; attempt++) {
            try {
                deletion.run();
                return;
            } catch (IOException e) {
                if (attempt == DELETION_ATTEMPTS) {
                    throw e;
                }
                Thread.sleep(DELETION_DELAY);
            }
        }
    }

}
