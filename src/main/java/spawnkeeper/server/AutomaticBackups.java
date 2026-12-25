package spawnkeeper.server;

import spawnkeeper.model.BackupSchedule;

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

    private volatile BackupSchedule schedule = BackupSchedule.OFF;
    private volatile Result result;
    private volatile boolean working;

    /** Returns the settings of all servers by server ID. */
    static Map<String, BackupSchedule> schedules(List<Server> servers) {
        return servers.stream().collect(Collectors.toMap(
                server -> server.profile().id(), server -> server.automaticBackups().schedule()));
    }

    public BackupSchedule schedule() {
        return schedule;
    }

    /** The last result since the application was started or the backups were turned on. Null if there is none. */
    public Result result() {
        return result;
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
