package io.github.justedlev.spawnkeeper.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.Duration;

/**
 * When a server is backed up automatically.
 *
 * @param intervalHours hours between two backups, or 0 for no automatic backups
 * @param keep          how many automatic backups to keep
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record BackupSchedule(int intervalHours, int keep) {

    private static final int DEFAULT_KEEP = 10;
    public static final BackupSchedule OFF = new BackupSchedule(0, DEFAULT_KEEP);

    public BackupSchedule {
        intervalHours = Math.max(0, intervalHours);
        // A missing or damaged number must not delete more backups than the default does.
        keep = keep < 1 ? DEFAULT_KEEP : keep;
    }

    public boolean enabled() {
        return intervalHours > 0;
    }

    public Duration interval() {
        return Duration.ofHours(intervalHours);
    }

}
