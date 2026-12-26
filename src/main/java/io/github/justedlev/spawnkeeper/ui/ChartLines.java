package io.github.justedlev.spawnkeeper.ui;

import io.github.justedlev.spawnkeeper.server.UsageHistory;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalDouble;
import java.util.function.Function;

/**
 * Calculates what a chart draws.
 */
final class ChartLines {

    private static final double[] STEPS = {1, 2, 4, 6, 10};

    private ChartLines() {
    }

    /**
     * One position of a line.
     */
    record Position(long nanos, double value) {
    }

    /**
     * Turns measurements into lines. An unknown value ends a line, so it leaves a gap.
     *
     * <p>An hour has more measurements than a chart has pixels, so those within one step are drawn as their highest
     * value. The steps do not depend on the current time. Otherwise, old parts of the chart would flicker.
     */
    static List<List<Position>> of(
            List<UsageHistory.Point> points, Function<UsageHistory.Point, OptionalDouble> value,
            long from, long step
    ) {
        List<List<Position>> lines = new ArrayList<>();
        List<Position> line = null;
        for (UsageHistory.Point point : points) {
            // System.nanoTime() can overflow, so times are only compared by their difference.
            if (point.nanos() - from < 0) {
                continue;
            }
            OptionalDouble known = value.apply(point);
            if (known.isEmpty()) {
                line = null;
                continue;
            }
            if (line == null) {
                line = new ArrayList<>();
                lines.add(line);
            }
            Position next = new Position(point.nanos(), known.getAsDouble());
            if (!line.isEmpty() && Math.floorDiv(line.getLast().nanos(), step) == Math.floorDiv(next.nanos(), step)) {
                next = new Position(next.nanos(), Math.max(next.value(), line.removeLast().value()));
            }
            line.add(next);
        }
        return lines;
    }

    /**
     * The smallest of 5, 15, 30, and 60 minutes that contains the oldest measurement.
     */
    static int minutes(List<UsageHistory.Point> points, long now) {
        double age = points.isEmpty() ? 0 : (now - points.getFirst().nanos()) / 60e9;
        return age <= 5 ? 5 : age <= 15 ? 15 : age <= 30 ? 30 : 60;
    }

    /**
     * A round number that is not smaller than the value, and whose half is also round.
     */
    static double roundUp(double value) {
        double power = Math.pow(10, Math.floor(Math.log10(value)));
        for (double step : STEPS) {
            // Allows for the inexact result of the logarithm.
            if (step * power >= value * (1 - 1e-9)) {
                return step * power;
            }
        }
        return 10 * power;
    }

    /**
     * Like {@link #roundUp}, for bytes: 1, 1.5, or 2 times a power of two.
     */
    static double roundUpBytes(double value) {
        double power = Math.pow(2, Math.floor(Math.log(value) / Math.log(2) + 1e-9));
        return value <= power ? power : value <= 1.5 * power ? 1.5 * power : 2 * power;
    }
}
