package io.github.justedlev.spawnkeeper.server;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.OptionalDouble;
import java.util.OptionalLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UsageSampleTest {

    private static final long SECOND = 1_000_000_000;

    private static UsageSample sample(
            long nanos, Map<Long, Long> cpu, Map<String, Long> received,
            Map<String, Long> sent
    ) {
        return new UsageSample(nanos, cpu, OptionalLong.of(1000), received, sent);
    }

    @Test
    void calculatesUsageBetweenSamples() {
        // System.nanoTime() can be negative.
        UsageSample first = sample(
                -SECOND,
                Map.of(1L, 5000L),
                Map.of("a", 100L, "b", 7000L),
                Map.of("a", 0L, "b", 10L)
        );
        UsageSample second = sample(
                SECOND,
                Map.of(1L, 7000L),
                Map.of("a", 300L, "b", 7000L),
                Map.of("a", 40L, "b", 30L)
        );
        ResourceUsage usage = second.since(first, 4);
        assertEquals(0.25, usage.cpu().orElseThrow(), 1e-9);
        assertEquals(1000, usage.memory().orElseThrow());
        assertEquals(100, usage.computerDownload().orElseThrow(), 1e-9);
        assertEquals(30, usage.computerUpload().orElseThrow(), 1e-9);
    }

    @Test
    void firstSampleOnlyHasMemory() {
        UsageSample first = sample(0, Map.of(1L, 5000L), Map.of("a", 100L), Map.of("a", 100L));
        ResourceUsage expected = new ResourceUsage(
                OptionalDouble.empty(), OptionalLong.of(1000),
                OptionalDouble.empty(), OptionalDouble.empty()
        );
        assertEquals(expected, first.since(null, 4));
        assertEquals(expected, first.since(first, 4));
    }

    @Test
    void unavailableCountersAreUnknown() {
        UsageSample first = new UsageSample(0, Map.of(), OptionalLong.empty(), Map.of(), Map.of());
        UsageSample second = new UsageSample(SECOND, Map.of(), OptionalLong.empty(), Map.of(), Map.of());
        assertEquals(ResourceUsage.UNKNOWN, second.since(first, 4));
    }

    @Test
    void ignoresCountersThatAppearDisappearOrStartAgain() {
        UsageSample first = sample(
                0,
                Map.of(1L, 100L, 2L, 900L),
                Map.of("gone", 9L, "reset", 500L, "a", 1L),
                Map.of("a", 1L)
        );
        UsageSample second = sample(
                SECOND,
                Map.of(1L, 600L, 3L, 800L),
                Map.of("new", 9999L, "reset", 5L, "a", 3L),
                Map.of("b", 1L)
        );
        ResourceUsage usage = second.since(first, 1);
        assertEquals(0.5, usage.cpu().orElseThrow(), 1e-9);
        assertEquals(2, usage.computerDownload().orElseThrow(), 1e-9);
        assertTrue(usage.computerUpload().isEmpty());
    }

    @Test
    void cpuNeverExceedsWholeComputer() {
        UsageSample first = sample(0, Map.of(1L, 0L), Map.of(), Map.of());
        assertEquals(1, sample(SECOND, Map.of(1L, 2100L), Map.of(), Map.of()).since(first, 2).cpu().orElseThrow());
    }
}
