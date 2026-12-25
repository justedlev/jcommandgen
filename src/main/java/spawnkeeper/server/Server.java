package spawnkeeper.server;

import spawnkeeper.UserException;
import spawnkeeper.model.ServerProfile;

import java.io.IOException;

/** A managed server: its saved profile and its process. */
public final class Server {

    /** Work on the files of a server that must not run meanwhile. */
    @FunctionalInterface
    public interface Work {
        void run() throws IOException, UserException;
    }

    private final ServerProcess process = new ServerProcess();
    private volatile ServerProfile profile;

    Server(ServerProfile profile) {
        this.profile = profile;
    }

    public ServerProfile profile() {
        return profile;
    }

    void setProfile(ServerProfile profile) {
        this.profile = profile;
    }

    public ServerProcess process() {
        return process;
    }

    public void start() throws UserException, IOException {
        process.start(profile);
    }

    /** Runs the work while the server is stopped and reserved, so it cannot be started until the work ends. */
    public void whileStopped(Work work) throws IOException, UserException {
        if (process.state().isActive()) {
            throw new UserException("error.server.running");
        }
        process.reserve(true);
        try {
            work.run();
        } finally {
            process.release();
        }
    }

    /** Whether the server is reserved for a backup, a restore, or a change of its mods. */
    public boolean isBusy() {
        return process.isReserved();
    }

    public void restart() {
        process.restart(profile);
    }

}
