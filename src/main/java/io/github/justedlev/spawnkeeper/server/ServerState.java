package io.github.justedlev.spawnkeeper.server;

public enum ServerState {

    STOPPED, STARTING, RUNNING, STOPPING, CRASHED;

    /**
     * Whether a server process exists in this state.
     */
    public boolean isActive() {
        return this == STARTING || this == RUNNING || this == STOPPING;
    }
}
