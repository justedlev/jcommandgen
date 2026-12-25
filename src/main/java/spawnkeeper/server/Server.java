package spawnkeeper.server;

import spawnkeeper.UserException;
import spawnkeeper.model.ServerProfile;

import java.io.IOException;
import java.util.concurrent.Callable;

/** A managed server: its saved profile and its process. */
public final class Server {

    private final ServerProcess process = new ServerProcess();
    private volatile ServerProfile profile;
    private final AutomaticBackups automaticBackups = new AutomaticBackups();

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

    /** Whether the server's files are being backed up, restored, or deleted. */
    public boolean isBusy() {
        return process.isReserved();
    }

    /** Changes files of the stopped server. Meanwhile it is busy: it cannot be started, removed, or backed up. */
    public <T> T whileStopped(Callable<T> work) throws Exception {
        synchronized (process) {
            if (process.state().isActive()) {
                throw new UserException("error.server.running");
            }
            process.reserve(true);
        }
        try {
            return work.call();
        } finally {
            process.release();
        }
    }

    public void restart() {
        process.restart(profile);
    }

    public AutomaticBackups automaticBackups() {
        return automaticBackups;
    }

}
