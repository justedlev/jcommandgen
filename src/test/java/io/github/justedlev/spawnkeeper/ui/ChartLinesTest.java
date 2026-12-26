package io.github.justedlev.spawnkeeper.ui;

import io.github.justedlev.spawnkeeper.server.ResourceUsage;
import io.github.justedlev.spawnkeeper.server.UsageHistory;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChartLinesTest {

    /**
     * @param players negative if unknown
     */
    private static UsageHistory.Point point(long nanos, int players) {
        return new UsageHistory.Point(
                nanos, players < 0 ? OptionalInt.empty() : OptionalInt.of(players),
                ResourceUsage.UNKNOWN
        );
    }

    private static List<List<ChartLines.Position>> lines(List<UsageHistory.Point> points, long from, long step) {
        return ChartLines.of(
                points, point -> point.players().isEmpty() ? OptionalDouble.empty()
                        : OptionalDouble.of(point.players().getAsInt()), from, step
        );
    }

    @Test
    void unknownValuesLeaveGap() {
        List<UsageHistory.Point> points = List.of(
                point(-20, 1),
                point(-10, 0),
                point(0, -1),
                point(10, -1),
                point(20, 3)
        );
        assertEquals(
                List.of(
                        List.of(new ChartLines.Position(-20, 1), new ChartLines.Position(-10, 0)),
                        List.of(new ChartLines.Position(20, 3))
                ), lines(points, -100, 5)
        );
        assertEquals(List.of(), lines(List.of(point(0, -1)), -100, 5));
    }

    @Test
    void combinesCloseValuesAndLeavesOutOldOnes() {
        List<UsageHistory.Point> points = IntStream.range(0, 100).mapToObj(i -> point(i, i % 10)).toList();
        List<List<ChartLines.Position>> lines = lines(points, 50, 10);
        assertEquals(1, lines.size());
        assertEquals(5, lines.getFirst().size());
        assertTrue(lines.getFirst().stream().allMatch(position -> position.value() == 9));
    }

    @Test
    void choosesRange() {
        long minute = 60_000_000_000L;
        assertEquals(5, ChartLines.minutes(List.of(), 0));
        assertEquals(5, ChartLines.minutes(List.of(point(0, 1)), 4 * minute));
        assertEquals(15, ChartLines.minutes(List.of(point(0, 1)), 6 * minute));
        assertEquals(30, ChartLines.minutes(List.of(point(0, 1)), 16 * minute));
        assertEquals(60, ChartLines.minutes(List.of(point(0, 1)), 60 * minute));
    }

    @Test
    void roundsEndOfAxis() {
        assertEquals(4, ChartLines.roundUp(4));
        assertEquals(10, ChartLines.roundUp(7));
        assertEquals(20, ChartLines.roundUp(11));
        assertEquals(1000, ChartLines.roundUp(1000));
        assertEquals(0.1, ChartLines.roundUp(0.1), 1e-12);
        assertEquals(1, ChartLines.roundUp(0.61), 1e-12);
        assertEquals(2048, ChartLines.roundUpBytes(2048));
        assertEquals(3072, ChartLines.roundUpBytes(2049));
        assertEquals(4096, ChartLines.roundUpBytes(3073));
    }
}
