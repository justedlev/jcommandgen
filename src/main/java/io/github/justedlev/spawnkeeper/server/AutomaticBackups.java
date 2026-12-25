package io.github.justedlev.spawnkeeper.server;

import io.github.justedlev.spawnkeeper.model.BackupSchedule;
import lombok.Getter;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** The automatic backups of one server: their settings and how the last one went. All methods are thread-safe. */
public final class AutomaticBackups {

    /**
     * How the last automatic backup went.
     *
     * @param created the new backup, or null if it failed
     * @param error   why the backup failed or, if there is a new one, why old ones were not deleted. Null if all is well.
     */
    public record Result(Instant time, Path created, Throwable error) {
    }

    @Getter
    private volatile BackupSchedule schedule = BackupSchedule.OFF;
    /** The last result since the application was started or the backups were turned on. Null if there is none. */
    @Getter
    private volatile Result result;
    private volatile boolean working;

    /** Returns the settings of all servers by server ID. */
    static Map<String, BackupSchedule> schedules(List<Server> servers) {
        return servers.stream().collect(Collectors.toMap(
                server -> server.profile().id(), server -> server.automaticBackups().schedule()));
    }

    /** Whether an automatic backup is being made. */
    public boolean isWorking() {
        return working;
    }

    /** Whether the user should look at the last result. */
    public boolean hasProblem() {
        Result last = result;
        return schedule.enabled() && last != null && last.error() != null;
    }

    void setSchedule(BackupSchedule schedule) {
        this.schedule = schedule;
        if (!schedule.enabled()) {
            result = null;
        }
    }

    void setResult(Result result) {
        this.result = result;
    }

    void setWorking(boolean working) {
        this.working = working;
    }

}
