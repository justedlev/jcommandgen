package io.github.justedlev.spawnkeeper.ui;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ConsoleLineTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "[12:00:00] [Server thread/ERROR]: Broken",
            "[12:00:00 ERROR]: Broken",
            "[25Dec2026 12:00:00.123] [main/FATAL] [net.minecraft/MAIN]: Broken",
            "2013-10-01 12:00:00 [SEVERE] Broken",
            "12:00:00 [SEVERE] Broken",
            "Exception in thread \"main\" java.lang.IllegalStateException",
            "java.lang.OutOfMemoryError: Java heap space",
            "Error: Unable to access jarfile server.jar"})
    void recognizesErrors(String text) {
        assertEquals(ConsoleLine.Kind.ERROR, ConsoleLine.after(null, text).kind());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "[12:00:00] [Server thread/WARN]: Careful",
            "[12:00:00 WARN]: Careful",
            "2013-10-01 12:00:00 [WARNING] Careful"})
    void recognizesWarnings(String text) {
        assertEquals(ConsoleLine.Kind.WARNING, ConsoleLine.after(null, text).kind());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "[12:00:00] [Server thread/INFO]: <Player> [ERROR] fake",
            "[12:00:00] [Server thread/INFO]: Loaded without Error: none",
            "2013-10-01 12:00:00 [INFO] <Player> [SEVERE] fake",
            "[Spawnkeeper] Exit code: 0",
            "Loading libraries, please wait...",
            ""})
    void otherLinesAreNoProblems(String text) {
        ConsoleLine line = ConsoleLine.after(null, text);
        assertEquals(ConsoleLine.Kind.OTHER, line.kind());
        assertFalse(line.isProblem());
    }

    @Test
    void problemsIncludeLinesThatBelongToThem() {
        List<String> problems = lines("[12:00:00] [main/INFO]: Starting",
                "[12:00:01] [main/ERROR]: Broken",
                "Something without a level",
                "\tat com.example.Main.main(Main.java:1)",
                "> list",
                "\t... 3 more",
                "[12:00:02] [main/INFO]: Continuing",
                "\tdetails of an ordinary line",
                "[12:00:03 WARN]: Careful",
                "  because of this",
                "[Spawnkeeper] Exit code: 1").stream().filter(ConsoleLine::isProblem).map(ConsoleLine::text).toList();
        assertEquals(List.of("[12:00:01] [main/ERROR]: Broken", "Something without a level",
                "\tat com.example.Main.main(Main.java:1)", "\t... 3 more", "[12:00:03 WARN]: Careful",
                "  because of this"), problems);
    }

    @Test
    void searchFollowsLines() {
        List<ConsoleLine> lines = lines("one [a", "two", "ONE [A", "one [a one [a", "four");
        ConsoleSearch search = new ConsoleSearch();
        search.start("One [A", lines.subList(0, 3));
        assertEquals(2, search.count());
        assertEquals(0, search.position());
        assertEquals(lines.get(2), search.nearest(1).orElseThrow());
        search.add(lines.subList(3, 5));
        assertEquals(3, search.count());
        assertEquals(2, search.position());
        assertEquals(2, search.in(lines.get(3).text()).size());
        assertEquals(lines.get(3), search.next(0).orElseThrow());
        assertEquals(lines.get(0), search.next(0).orElseThrow());
        assertEquals(lines.get(3), search.previous(0).orElseThrow());

        // The found line can leave the console, and then the search continues from its place.
        search.next(0);
        search.removeBefore(1);
        assertEquals(0, search.position());
        assertEquals(lines.get(2), search.next(0).orElseThrow());
        search.start("", lines);
        assertEquals(0, search.count());
        assertTrue(search.next(0).isEmpty());
        assertEquals(List.of(), search.in("one"));
    }

    private static List<ConsoleLine> lines(String... texts) {
        List<ConsoleLine> lines = new ArrayList<>();
        for (String text : texts) {
            lines.add(ConsoleLine.after(lines.isEmpty() ? null : lines.getLast(), text));
        }
        return lines;
    }

}
