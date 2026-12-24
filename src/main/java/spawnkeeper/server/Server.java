package spawnkeeper.server;

import spawnkeeper.UserException;
import spawnkeeper.model.ServerProfile;

import java.io.IOException;

/** A managed server: its saved profile and its process. */
public final class Server {

    private final ServerProcess process = new ServerProcess();
    private volatile ServerProfile profile;
    private boolean busy;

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

    public synchronized void start() throws UserException, IOException {
        if (busy) {
            throw new UserException("error.server.busy");
        }
        process.start(profile);
    }

    /** Whether the world files are being backed up or restored. */
    public synchronized boolean isBusy() {
        return busy;
    }

    /** Reserves the world files. Until {@link #release()}, the server cannot be started. */
    synchronized void reserve(boolean onlyStopped) throws UserException {
        if (busy) {
            throw new UserException("error.server.busy");
        }
        if (onlyStopped && process.state().isActive()) {
            throw new UserException("error.backup.running");
        }
        busy = true;
    }

    synchronized void release() {
        busy = false;
    }

    public void restart() {
        process.restart(profile);
    }

}
