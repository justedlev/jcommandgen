package io.github.justedlev.spawnkeeper.server;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.function.Supplier;

/**
 * Regularly measures all running servers and adds the results to their {@link UsageHistory}. It uses its own thread,
 * because the operating system can take a while to answer.
 */
public final class UsageMonitor implements AutoCloseable {

    private final Duration interval;
    private final Supplier<List<Server>> servers;
    /**
     * The last sample of every running server. Only used by the thread.
     */
    private final Map<Server, Measured> measured = new HashMap<>();
    private UsageReader reader;
    private boolean closed;

    /**
     * @param sample null if the last measurement failed
     */
    private record Measured(ProcessHandle process, UsageSample sample) {
    }

    /**
     * @param interval time between two measurements
     * @param servers  returns the current list of servers and is called for every measurement
     */
    public UsageMonitor(Duration interval, Supplier<List<Server>> servers) {
        this.interval = interval;
        this.servers = servers;
        Thread thread = new Thread(this::run, "resource-usage");
        thread.setDaemon(true);
        thread.start();
    }

    @Override
    public synchronized void close() {
        closed = true;
        notifyAll();
    }

    private void run() {
        try {
            long due = System.nanoTime();
            while (awaitDue(due)) {
                due = System.nanoTime() + interval.toNanos();
                measureAll();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Returns false when closed.
     */
    private synchronized boolean awaitDue(long due) throws InterruptedException {
        while (!closed) {
            long remaining = due - System.nanoTime();
            if (remaining <= 0) {
                return true;
            }
            // Rounded up, because 0 would wait forever.
            wait(remaining / 1_000_000 + 1);
        }
        return false;
    }

    private void measureAll() {
        List<Server> current = servers.get();
        measured.keySet().retainAll(current);
        UsageReader.Traffic traffic = null;
        for (Server server : current) {
            ProcessHandle process = server.process().handle().orElse(null);
            if (process == null) {
                measured.remove(server);
                server.usage().gap(System.nanoTime());
                continue;
            }
            Measured previous = measured.get(server);
            if (previous == null || !previous.process().equals(process)) {
                previous = new Measured(process, null);
                server.usage().begin(System.nanoTime());
            }
            UsageSample sample = null;
            ResourceUsage usage = ResourceUsage.UNKNOWN;
            try {
                if (reader == null) {
                    reader = new UsageReader();
                }
                if (traffic == null) {
                    // The same for all servers.
                    traffic = reader.readTraffic();
                }
                sample = reader.read(process, traffic);
                usage = sample.since(previous.sample(), reader.processors());
            } catch (RuntimeException | LinkageError e) {
                // For example, the native library cannot be loaded. The server itself is not affected.
                sample = null;
            }
            measured.put(server, new Measured(process, sample));
            server.usage().add(new UsageHistory.Point(
                    System.nanoTime(),
                    OptionalInt.of(server.process().players().size()), usage
            ));
        }
    }
}
