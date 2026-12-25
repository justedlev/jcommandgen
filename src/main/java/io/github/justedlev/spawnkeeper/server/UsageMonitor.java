package io.github.justedlev.spawnkeeper.server;

import java.time.Duration;
import java.util.Objects;

/**
 * Measures one server regularly on its own thread, because the operating system can take a while to answer.
 * All methods are thread-safe and return immediately.
 */
public final class UsageMonitor implements AutoCloseable {

    private final Duration interval;

    private ProcessHandle watched;
    private ResourceUsage latest = ResourceUsage.UNKNOWN;
    private boolean closed;

    /** @param interval time between two measurements */
    public UsageMonitor(Duration interval) {
        this.interval = interval;
        Thread thread = new Thread(this::run, "resource-usage");
        thread.setDaemon(true);
        thread.start();
    }

    /** Selects the server to measure. Call it as often as needed: the same server continues to be measured. */
    public synchronized void watch(ServerProcess server) {
        ProcessHandle process = server == null ? null : server.handle().orElse(null);
        if (!Objects.equals(process, watched)) {
            watched = process;
            latest = ResourceUsage.UNKNOWN;
            notifyAll();
        }
    }

    /** The last measurement of the watched server. */
    public synchronized ResourceUsage latest() {
        return latest;
    }

    @Override
    public synchronized void close() {
        closed = true;
        notifyAll();
    }

    private void run() {
        UsageReader reader = null;
        ProcessHandle process = null;
        UsageSample previous = null;
        try {
            while (true) {
                ProcessHandle next = awaitNext(process);
                if (next == null) {
                    return;
                }
                if (!next.equals(process)) {
                    process = next;
                    previous = null;
                }
                ResourceUsage usage;
                try {
                    if (reader == null) {
                        reader = new UsageReader();
                    }
                    UsageSample sample = reader.read(process);
                    usage = sample.since(previous, reader.processors());
                    previous = sample;
                } catch (RuntimeException | LinkageError e) {
                    // For example, the native library cannot be loaded. The server itself is not affected.
                    usage = ResourceUsage.UNKNOWN;
                    previous = null;
                }
                publish(process, usage);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Waits until the next measurement is due. A newly selected server is due at once. Returns null when closed. */
    private synchronized ProcessHandle awaitNext(ProcessHandle measured) throws InterruptedException {
        long due = System.nanoTime() + interval.toNanos();
        while (!closed) {
            if (watched == null) {
                wait();
                continue;
            }
            long remaining = (due - System.nanoTime()) / 1_000_000;
            if (!watched.equals(measured) || remaining <= 0) {
                return watched;
            }
            wait(remaining);
        }
        return null;
    }

    private synchronized void publish(ProcessHandle process, ResourceUsage usage) {
        // Another server may have been selected during the measurement.
        if (process.equals(watched)) {
            latest = usage;
        }
    }

}
