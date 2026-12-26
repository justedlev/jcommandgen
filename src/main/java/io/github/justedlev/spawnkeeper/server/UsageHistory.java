package io.github.justedlev.spawnkeeper.server;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.List;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.OptionalLong;

/**
 * The measurements of one server during the last hour, only kept in memory. All methods are thread-safe.
 */
public final class UsageHistory {

    /**
     * How far back the measurements go.
     */
    public static final Duration LENGTH = Duration.ofHours(1);

    private final ArrayDeque<Point> points = new ArrayDeque<>();
    private OptionalDouble highestCpu = OptionalDouble.empty();
    private OptionalLong highestMemory = OptionalLong.empty();

    /**
     * The values at one moment.
     *
     * @param nanos   when they were measured, from {@link System#nanoTime()}
     * @param players how many players were online; empty if the server was not running
     */
    public record Point(long nanos, OptionalInt players, ResourceUsage usage) {

        private boolean isGap() {
            return players.isEmpty() && usage.equals(ResourceUsage.UNKNOWN);
        }
    }

    /**
     * Begins a new run of the server, which has its own highest values.
     */
    synchronized void begin(long nanos) {
        gap(nanos);
        highestCpu = OptionalDouble.empty();
        highestMemory = OptionalLong.empty();
    }

    synchronized void add(Point point) {
        points.addLast(point);
        point.usage().cpu().ifPresent(cpu ->
                highestCpu = OptionalDouble.of(Math.max(cpu, highestCpu.orElse(0))));
        point.usage().memory().ifPresent(memory ->
                highestMemory = OptionalLong.of(Math.max(memory, highestMemory.orElse(0))));
        dropOld(point.nanos());
    }

    /**
     * Marks that the server is not measured now, so that charts do not connect the values before and after.
     */
    synchronized void gap(long nanos) {
        if (!points.isEmpty() && !points.getLast().isGap()) {
            points.addLast(new Point(nanos, OptionalInt.empty(), ResourceUsage.UNKNOWN));
        }
        dropOld(nanos);
    }

    private void dropOld(long now) {
        while (!points.isEmpty() && now - points.getFirst().nanos() > LENGTH.toNanos()) {
            points.removeFirst();
        }
    }

    /**
     * All measurements, the oldest first. Points without any value separate the runs of the server.
     */
    public synchronized List<Point> points() {
        return List.copyOf(points);
    }

    /**
     * The last measurement, or unknown values if the server is not measured.
     */
    public synchronized ResourceUsage latest() {
        return points.isEmpty() ? ResourceUsage.UNKNOWN : points.getLast().usage();
    }

    /**
     * The highest share of the processors since the last start of the server.
     */
    public synchronized OptionalDouble highestCpu() {
        return highestCpu;
    }

    /**
     * The highest number of bytes since the last start of the server.
     */
    public synchronized OptionalLong highestMemory() {
        return highestMemory;
    }
}
