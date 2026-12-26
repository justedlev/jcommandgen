package io.github.justedlev.spawnkeeper.server;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.OptionalLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UsageHistoryTest {

    private static final long MINUTE = 60_000_000_000L;

    private final UsageHistory history = new UsageHistory();

    private void add(long nanos, double cpu, long memory) {
        history.add(new UsageHistory.Point(
                nanos, OptionalInt.of(0), new ResourceUsage(
                OptionalDouble.of(cpu),
                OptionalLong.of(memory), OptionalDouble.empty(), OptionalDouble.empty()
        )
        ));
    }

    @Test
    void startsEmpty() {
        history.gap(0);
        assertEquals(List.of(), history.points());
        assertEquals(ResourceUsage.UNKNOWN, history.latest());
        assertTrue(history.highestCpu().isEmpty());
        assertTrue(history.highestMemory().isEmpty());
    }

    @Test
    void keepsLastHour() {
        // System.nanoTime() can be negative and can overflow.
        long start = Long.MAX_VALUE - 10 * MINUTE;
        for (int minute = 0; minute <= 90; minute++) {
            add(start + minute * MINUTE, 0.1, minute);
        }
        assertEquals(61, history.points().size());
        assertEquals(30, history.points().getFirst().usage().memory().orElseThrow());
        assertEquals(90, history.latest().memory().orElseThrow());

        history.gap(start + 200 * MINUTE);
        assertEquals(1, history.points().size());
    }

    @Test
    void separatesRunsWithOneGap() {
        add(1, 0.1, 10);
        history.gap(2);
        history.gap(3);
        history.begin(4);
        add(5, 0.2, 20);
        assertEquals(List.of(1L, 2L, 5L), history.points().stream().map(UsageHistory.Point::nanos).toList());
        assertTrue(history.points().get(1).players().isEmpty());
    }

    @Test
    void highestValuesStartAgainWithServer() {
        add(1, 0.5, 100);
        add(2, 0.1, 300);
        add(3, 0.2, 200);
        history.gap(4);
        assertEquals(0.5, history.highestCpu().orElseThrow());
        assertEquals(300, history.highestMemory().orElseThrow());

        history.begin(5);
        assertTrue(history.highestCpu().isEmpty());
        add(6, 0.3, 50);
        assertEquals(0.3, history.highestCpu().orElseThrow());
        assertEquals(50, history.highestMemory().orElseThrow());
    }
}
