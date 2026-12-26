package io.github.justedlev.spawnkeeper.download;

import io.github.justedlev.spawnkeeper.UserException;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Path;
import java.util.List;
import java.util.function.DoubleConsumer;

/**
 * A service that provides servers of one type.
 */
public interface ServerSource {

    /**
     * @param stable  whether the source recommends this version for normal use
     * @param details where the source describes what to download
     */
    record Version(String id, boolean stable, URI details) {
    }

    /**
     * @param jar         the file that starts the server: its {@code .jar} file, or the run script of Forge or NeoForge
     * @param javaVersion major Java version the server needs, or 0 if unknown
     */
    record Download(Path jar, int javaVersion) {
    }

    /**
     * Receives the share of the download that is complete, from 0 to 1. Called from the thread that downloads.
     */
    interface Progress extends DoubleConsumer {

        /**
         * The download is complete, and now an installer runs, which does not report how far it is.
         */
        default void installing() {
        }
    }

    /**
     * Returns all versions, newest first.
     */
    List<Version> versions() throws IOException, InterruptedException, UserException;

    /**
     * Downloads the server to the given directory, checks the file, and installs the server if it needs that.
     * Interrupting the thread cancels it.
     */
    Download download(Version version, Path directory, Progress progress)
            throws IOException, InterruptedException, UserException;
}
