package io.github.justedlev.spawnkeeper.download;

import io.github.justedlev.spawnkeeper.UserException;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Path;
import java.util.List;
import java.util.function.DoubleConsumer;

/** A service that provides servers of one type. */
public interface ServerSource {

    /**
     * @param stable  whether the source recommends this version for normal use
     * @param details where the source describes what to download
     */
    record Version(String id, boolean stable, URI details) {
    }

    /** @param javaVersion major Java version the server needs, or 0 if unknown */
    record Download(Path jar, int javaVersion) {
    }

    /** Returns all versions, newest first. */
    List<Version> versions() throws IOException, InterruptedException, UserException;

    /** Downloads the server to {@code server.jar} in the given directory and checks the file. */
    Download download(Version version, Path directory, DoubleConsumer progress)
            throws IOException, InterruptedException, UserException;

}
