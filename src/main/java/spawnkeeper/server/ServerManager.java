package spawnkeeper.server;

import spawnkeeper.UserException;
import spawnkeeper.files.AppStorage;
import spawnkeeper.model.ServerProfile;
import spawnkeeper.model.BackupSchedule;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** The list of managed servers. Every change is saved immediately. */
public final class ServerManager {

    private final AppStorage storage;
    private final List<Server> servers = new ArrayList<>();

    public ServerManager(AppStorage storage) throws IOException {
        this.storage = storage;
        var schedules = storage.loadBackupSchedules();
        for (ServerProfile profile : storage.loadServers()) {
            Server server = new Server(profile);
            BackupSchedule schedule = schedules.get(profile.id());
            server.automaticBackups().setSchedule(schedule == null ? BackupSchedule.OFF : schedule);
            servers.add(server);
        }
    }

    public List<Server> servers() {
        return List.copyOf(servers);
    }

    public Server add(ServerProfile profile) throws UserException, IOException {
        profile.validate();
        for (Server server : servers) {
            // Two servers in one directory would share, and corrupt, the same world.
            if (server.profile().directoryPath().equals(profile.directoryPath())) {
                throw new UserException("error.server.duplicate", server.profile().name());
            }
        }
        Server server = new Server(profile);
        servers.add(server);
        try {
            save();
        } catch (IOException e) {
            servers.remove(server);
            throw e;
        }
        return server;
    }

    public void update(Server server, ServerProfile profile) throws UserException, IOException {
        profile.validate();
        ServerProfile previous = server.profile();
        server.setProfile(profile);
        try {
            save();
        } catch (IOException e) {
            server.setProfile(previous);
            throw e;
        }
    }

    /** Changes the automatic backups of a server. Existing backups are not touched until the next one is made. */
    public void updateBackups(Server server, BackupSchedule schedule) throws IOException {
        AutomaticBackups automatic = server.automaticBackups();
        BackupSchedule previous = automatic.schedule();
        automatic.setSchedule(schedule);
        try {
            storage.saveBackupSchedules(AutomaticBackups.schedules(servers));
        } catch (IOException e) {
            automatic.setSchedule(previous);
            throw e;
        }
    }

    /** Removes the server from the list. Its files are not touched. */
    public void remove(Server server) throws UserException, IOException {
        if (server.process().state().isActive()) {
            throw new UserException("error.server.running");
        }
        // Never released after a successful removal, so a backup that is about to begin cannot use the folder.
        server.process().reserve(true);
        int index = servers.indexOf(server);
        servers.remove(server);
        try {
            save();
        } catch (IOException e) {
            servers.add(index, server);
            server.process().release();
            throw e;
        }
    }

    public boolean hasActiveServers() {
        return servers.stream().anyMatch(server -> server.process().state().isActive());
    }

    /** Whether any server is running, or its world is being backed up or restored. */
    public boolean hasUnfinishedWork() {
        return hasActiveServers() || servers.stream().anyMatch(Server::isBusy);
    }

    /** Stops the servers, except those that are being backed up. Call it again to stop them afterwards. */
    public void stopIdle() {
        for (Server server : servers) {
            ServerState state = server.process().state();
            boolean backingUp = server.isBusy() && (state == ServerState.STARTING || state == ServerState.RUNNING);
            if (!backingUp) {
                server.process().stop();
            }
        }
    }

    public void stopAll() {
        servers.forEach(server -> server.process().stop());
    }

    public void killAll() {
        servers.forEach(server -> server.process().kill());
    }

    private void save() throws IOException {
        storage.saveServers(servers.stream().map(Server::profile).toList());
    }

}
