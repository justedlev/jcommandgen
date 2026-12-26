package io.github.justedlev.spawnkeeper.ui;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConsoleLineTest {

    @ParameterizedTest
    @ValueSource(
            strings = {
                    "[12:00:00] [Server thread/ERROR]: Broken",
                    "[12:00:00 ERROR]: Broken",
                    "[25Dec2026 12:00:00.123] [main/FATAL] [net.minecraft/MAIN]: Broken",
                    "2013-10-01 12:00:00 [SEVERE] Broken",
                    "12:00:00 [SEVERE] Broken",
                    "Exception in thread \"main\" java.lang.IllegalStateException",
                    "java.lang.OutOfMemoryError: Java heap space",
                    "Error: Unable to access jarfile server.jar",
                    "Error occurred during initialization of VM",
                    "Caused by: java.io.IOException"}
    )
    void recognizesErrors(String text) {
        assertEquals(ConsoleLine.Kind.ERROR, ConsoleLine.after(null, text).kind());
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                    "[12:00:00] [Server thread/WARN]: Careful",
                    "[12:00:00 WARN]: Careful",
                    "2013-10-01 12:00:00 [WARNING] Careful"}
    )
    void recognizesWarnings(String text) {
        assertEquals(ConsoleLine.Kind.WARNING, ConsoleLine.after(null, text).kind());
    }

    /**
     * The formats come from the logging configurations of the servers and from what they really write.
     */
    @ParameterizedTest
    @CsvSource(
            delimiter = '|', ignoreLeadingAndTrailingWhitespace = false, value = {
            // Vanilla, Fabric, Quilt, and early Forge
            "[12:00:00] [Server thread/|INFO|]: |Hi: [a] b",
            "[12:00:00] [User Authenticator #1/|WARN|]: |Hi",
            "[12:00:00] [Server thread/|INFO|] [FML]: |Hi",
            // Paper, Folia, and Purpur
            "[12:00:00 |INFO|]: |Hi",
            "[12:00:00 |ERROR|]: |[Plugin] Hi",
            // Forge and NeoForge: in the console, without a marker, and in the log files
            "[12:00:00] [main/|INFO|] [cp.mo.mo.Launcher/MODLAUNCHER]: |Hi",
            "[12:00:00.123] [main/|INFO|] [Launcher/MODLAUNCHER]: |Hi",
            "[12:00:00] [Server thread/|DEBUG|] [minecraft/DedicatedServer]: |Hi",
            "[12:00:00] [main/|FATAL|] [ne.mi.Main/]: |Hi",
            "[25Dec2026 12:00:00.123] [main/|TRACE|] [net.minecraft.Main/]: |Hi",
            // Fabric and Quilt while they start
            "[12:00:00] [|INFO|] [FabricLoader/GameProvider]: |Hi",
            // Log4j itself, for example when Paper starts
            "2026-12-25T12:00:00.123456789Z ServerMain |WARN|' '|Hi",
            "2026-12-25 12:00:00,123 Server thread |ERROR|' '|Hi",
            // Minecraft 1.6 and earlier, also in CraftBukkit and with Forge
            "2013-10-01 12:00:00 [|INFO|] |Hi",
            "12:00:00 [|SEVERE|] |Hi",
            "2013-10-01 12:00:00 [|FINER|] |[ForgeModLoader] Hi"}
    )
    void separatesParts(String before, String level, String after, String message) {
        String text = before + level + after + message;
        ConsoleLine line = ConsoleLine.after(null, text);
        assertEquals(
                List.of(before, level, after, message), List.of(
                        text.substring(0, line.header().levelStart()),
                        text.substring(line.header().levelStart(), line.header().levelEnd()),
                        text.substring(line.header().levelEnd(), line.header().end()),
                        text.substring(line.header().end())
                )
        );
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                    "[12:00:00] [Server thread/INFO]: <Player> [ERROR] fake",
                    "[12:00:00] [Server thread/INFO]: <Player> [12:00:00] [Server thread/ERROR]: fake",
                    "[12:00:00] [Server thread/INFO]: [ERROR]: fake",
                    "[12:00:00] [Async Chat Thread - #0/INFO]: <Player> java.lang.Exception: fake",
                    "[12:00:00] [Server thread/INFO]: Loaded without Error: none",
                    "[12:00:00 INFO]: <Player> [12:00:00 ERROR]: fake",
                    "[12:00:00 INFO]: [Player] [12:00:00 WARN]: fake",
                    "[12:00:00] [Server thread/INFO] [minecraft/DedicatedServer]: <Player> [ERROR] fake",
                    "2013-10-01 12:00:00 [INFO] <Player> [SEVERE] fake",
                    "2013-10-01 12:00:00 [INFO] [Player] 12:00:00 [SEVERE] fake",
                    "2013-10-01 12:00:00 [INFO] fake ERROR fake"}
    )
    void playersCannotFakeLevels(String text) {
        ConsoleLine line = ConsoleLine.after(null, text);
        assertEquals(ConsoleLine.Kind.INFO, line.kind());
        assertEquals(ConsoleLine.Kind.INFO, line.look());
        assertFalse(line.isProblem());
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                    "[Spawnkeeper] Exit code: 0",
                    "[12:00:00] [Server thread/UNKNOWN]: Hi",
                    "[12:00:00 Hi",
                    "2013-10-01 12:00:00 <Player> fake ERROR fake",
                    "Loading libraries, please wait...",
                    "The word ERROR or java.lang.Exception later in a line",
                    "\tat com.example.Main.main(Main.java:1)",
                    ""}
    )
    void unknownLinesAreOrdinaryText(String text) {
        ConsoleLine line = ConsoleLine.after(null, text);
        assertEquals(ConsoleLine.Kind.OTHER, line.kind());
        assertEquals(ConsoleLine.Kind.OTHER, line.look());
        assertEquals(ConsoleLine.Header.NONE, line.header());
        assertFalse(line.isProblem());
    }

    /**
     * Players and mods control how long a line is.
     */
    @Test
    void acceptsVeryLongLines() {
        for (String part : List.of("[a]", "[", "a.", " ", "[a] ")) {
            assertEquals(ConsoleLine.Kind.OTHER, ConsoleLine.after(null, part.repeat(100_000)).kind());
        }
    }

    @Test
    void stackTraceLooksLikeItsProblem() {
        List<ConsoleLine.Kind> looks = lines(
                "[12:00:01 WARN]: Careful",
                "java.io.IOException: Broken",
                "\tat com.example.Main.main(Main.java:1)",
                "> list",
                "Caused by: java.lang.IllegalStateException",
                "[12:00:02 ERROR]: Broken",
                "\tat com.example.Main.main(Main.java:1)",
                "[12:00:03 INFO]: Continuing",
                "java.lang.IllegalStateException",
                "\tat com.example.Main.main(Main.java:1)",
                "[12:00:04 WARN]: Careful",
                "Exception in thread \"main\" java.lang.IllegalStateException",
                "\tat com.example.Main.main(Main.java:1)"
        ).stream().map(ConsoleLine::look).toList();
        assertEquals(
                "WARNING WARNING WARNING COMMAND WARNING ERROR ERROR INFO ERROR ERROR WARNING ERROR ERROR",
                looks.stream().map(Enum::name).collect(Collectors.joining(" "))
        );
    }

    @Test
    void problemsIncludeLinesThatBelongToThem() {
        List<String> problems = lines(
                "[12:00:00] [main/INFO]: Starting",
                "[12:00:01] [main/ERROR]: Broken",
                "Something without a level",
                "\tat com.example.Main.main(Main.java:1)",
                "> list",
                "\t... 3 more",
                "[12:00:02] [main/INFO]: Continuing",
                "\tdetails of an ordinary line",
                "[12:00:03 WARN]: Careful",
                "  because of this",
                "[Spawnkeeper] Exit code: 1"
        ).stream().filter(ConsoleLine::isProblem).map(ConsoleLine::text).toList();
        assertEquals(
                List.of(
                        "[12:00:01] [main/ERROR]: Broken", "Something without a level",
                        "\tat com.example.Main.main(Main.java:1)", "\t... 3 more", "[12:00:03 WARN]: Careful",
                        "  because of this"
                ), problems
        );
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
