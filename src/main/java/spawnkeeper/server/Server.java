package spawnkeeper.server;

import spawnkeeper.UserException;
import spawnkeeper.model.ServerProfile;

import java.io.IOException;

/** A managed server: its saved profile and its process. */
public final class Server {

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

    /** Whether the server's files are being backed up, restored, or deleted. */
    public boolean isBusy() {
        return process.isReserved();
    }

    public void restart() {
        process.restart(profile);
    }

}
