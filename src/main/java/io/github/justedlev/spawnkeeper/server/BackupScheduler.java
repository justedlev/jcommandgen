package io.github.justedlev.spawnkeeper.server;

import io.github.justedlev.spawnkeeper.files.Backups;
import io.github.justedlev.spawnkeeper.model.BackupSchedule;
import lombok.RequiredArgsConstructor;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Makes the automatic backups that are due.
 *
 * <p>Only running servers are backed up: the world of a stopped server does not change, and equal copies would push out
 * useful ones. A backup that became due while the server or the application was not running is made once, as soon as the
 * server runs.
 */
@RequiredArgsConstructor
public final class BackupScheduler {

    private final Clock clock;
    /** How long to wait after a failure, so that a full disk does not cause one attempt after another. */
    private final Duration retryDelay;
    private final AtomicBoolean checking = new AtomicBoolean();
    /** Only used while {@link #checking}. */
    private final Map<Server, Attempt> attempts = new HashMap<>();

    /** @param time when the last backup was attempted, or null if there is none */
    private record Attempt(Instant time, boolean failed) {
    }

    /**
     * Backs up the servers that are due, one after another, and returns when this is finished. Call it regularly outside
     * the interface thread. Does nothing if the previous call is still working.
     */
    public void check(List<Server> servers) throws InterruptedException {
        if (!checking.compareAndSet(false, true)) {
            return;
        }
        try {
            attempts.keySet().retainAll(servers);
            for (Server server : servers) {
                check(server);
            }
        } finally {
            checking.set(false);
        }
    }

    private void check(Server server) throws InterruptedException {
        AutomaticBackups automatic = server.automaticBackups();
        BackupSchedule schedule = automatic.schedule();
        if (!schedule.enabled() || server.isBusy() || server.process().state() != ServerState.RUNNING) {
            return;
        }
        Instant now = clock.instant();
        try {
            if (!isDue(server, schedule, now)) {
                return;
            }
            AutomaticBackups.Result result = WorldBackup.createAutomatic(server, clock);
            if (result != null) {
                attempts.put(server, new Attempt(now, false));
                automatic.setResult(result);
            }
        } catch (InterruptedException e) {
            throw e;
        } catch (Throwable e) {
            // Also errors such as OutOfMemoryError: without a record, the next check would try again at once.
            attempts.put(server, new Attempt(now, true));
            automatic.setResult(new AutomaticBackups.Result(now, null, e));
        }
    }

    private boolean isDue(Server server, BackupSchedule schedule, Instant now) throws IOException {
        Attempt last = attempts.get(server);
        if (last == null) {
            last = new Attempt(Backups.lastAutomatic(server.profile().directoryPath(), clock), false);
        } else if (last.time() != null && last.time().isAfter(now)) {
            // The clock was set back. Waiting for the old time could take years.
            last = new Attempt(now, last.failed());
        }
        attempts.put(server, last);
        Duration wait = last.failed() ? retryDelay : schedule.interval();
        return last.time() == null || !now.isBefore(last.time().plus(wait));
    }

}
