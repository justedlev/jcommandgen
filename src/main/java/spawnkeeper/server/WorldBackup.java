package spawnkeeper.server;

import spawnkeeper.UserException;
import spawnkeeper.files.Backups;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;

/** Creates and restores backups in coordination with the server process. */
public final class WorldBackup {

    private static final Duration SAVE_TIMEOUT = Duration.ofSeconds(60);

    private WorldBackup() {
    }

    /** Backs up the world. A running server is told to pause automatic saving meanwhile. */
    public static Path create(Server server) throws IOException, UserException, InterruptedException {
        server.reserve(false);
        try {
            return createReserved(server);
        } finally {
            server.release();
        }
    }

    private static Path createReserved(Server server) throws IOException, UserException, InterruptedException {
        ServerProcess process = server.process();
        Path directory = server.profile().directoryPath();
        ServerState state = process.state();
        if (!state.isActive()) {
            return Backups.create(directory);
        }
        if (state != ServerState.RUNNING) {
            throw new UserException("error.backup.busy");
        }
        process.send("save-off");
        try {
            if (!process.save(SAVE_TIMEOUT)) {
                throw new UserException("error.backup.save");
            }
            return Backups.create(directory);
        } finally {
            process.send("save-on");
        }
    }

    public static void restore(Server server, Path backup) throws IOException, UserException {
        server.reserve(true);
        try {
            Backups.restore(server.profile().directoryPath(), backup);
        } finally {
            server.release();
        }
    }

}
