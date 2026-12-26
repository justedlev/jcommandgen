package io.github.justedlev.spawnkeeper.server;

import io.github.justedlev.spawnkeeper.Configuration;
import io.github.justedlev.spawnkeeper.UserException;
import io.github.justedlev.spawnkeeper.model.ServerProfile;
import io.github.justedlev.spawnkeeper.mods.local.ServerSoftware;
import lombok.Getter;

import java.io.IOException;
import java.util.concurrent.Callable;

/**
 * A managed server: its saved profile and its process.
 */
@Getter
public final class Server {

    private final Configuration configuration;
    private final ServerProcess process;
    private volatile ServerProfile profile;
    private final AutomaticBackups automaticBackups = new AutomaticBackups();
    private final UsageHistory usage = new UsageHistory();

    Server(ServerProfile profile, Configuration configuration) {
        this.profile = profile;
        this.configuration = configuration;
        process = new ServerProcess(configuration);
    }

    void setProfile(ServerProfile profile) {
        this.profile = profile;
    }

    public void start() throws UserException, IOException {
        process.start(profile);
    }

    /**
     * Whether the server's files are being backed up, restored, or deleted.
     */
    public boolean isBusy() {
        return process.isReserved();
    }

    /**
     * Whether the server can be backed up while it runs, which automatic backups need. This can read files, so it does
     * not belong on the interface thread.
     */
    public boolean allowsBackupWhileRunning() {
        return process.state().isActive()
                ? process.savesOnRequest() : ServerSoftware.detect(profile).savesOnRequest();
    }

    /**
     * Changes files of the stopped server. Meanwhile it is busy: it cannot be started, removed, or backed up.
     */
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
}
