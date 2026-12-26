package io.github.justedlev.spawnkeeper.server;

import lombok.RequiredArgsConstructor;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * Thread-safe console history that keeps only the most recent lines.
 */
@RequiredArgsConstructor
public final class ConsoleLog {

    /**
     * @param lines    new lines, oldest first
     * @param position value to pass to the next {@link #readSince(long)} call
     */
    public record Chunk(List<String> lines, long position) {
    }

    /**
     * The highest number of lines.
     */
    private final int capacity;
    private final ArrayDeque<String> lines = new ArrayDeque<>();
    private long total;

    public synchronized void add(String line) {
        if (lines.size() == capacity) {
            lines.removeFirst();
        }
        lines.addLast(line);
        total++;
    }

    /**
     * Removes all lines. The position keeps growing, so readers still find the lines added later.
     */
    public synchronized void clear() {
        lines.clear();
    }

    public synchronized long position() {
        return total;
    }

    public synchronized Chunk readSince(long position) {
        long unread = Math.min(Math.max(total - position, 0), lines.size());
        List<String> result = new ArrayList<>(lines).subList((int) (lines.size() - unread), lines.size());
        return new Chunk(List.copyOf(result), total);
    }
}
