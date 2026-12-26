package io.github.justedlev.spawnkeeper.ui;

import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A line of the console.
 *
 * @param number  grows with each line, so lines with the same text differ
 * @param kind    what the start of this line says
 * @param problem {@link Kind#WARNING} or {@link Kind#ERROR} if this line, or the last one before a command, is part of
 *                one. It continues with the next lines if they have no time and level of their own.
 */
record ConsoleLine(long number, String text, Header header, Kind kind, Kind problem) {

    enum Kind {COMMAND, ERROR, WARNING, INFO, DEBUG, OTHER}

    /**
     * Where the level is in the text, and where the message begins. All are 0 if the format is unknown.
     */
    record Header(int levelStart, int levelEnd, int end) {

        static final Header NONE = new Header(0, 0, 0);
    }

    private static final String LEVEL =
            "(TRACE|DEBUG|INFO|WARN|WARNING|ERROR|FATAL|SEVERE|CONFIG|FINE|FINER|FINEST)";
    /**
     * Only the brackets at the start count, because players can write the others in the chat:
     * <ul>
     *   <li>"[12:00:00] [Server thread/INFO]: " in Vanilla, Fabric, and Quilt
     *   <li>"[12:00:00 INFO]: " in Paper, Folia, and Purpur. The name of a plugin follows after the colon, where it
     *       looks the same as a message from a player.
     *   <li>"[12:00:00] [main/INFO] [minecraft/Main]: " in Forge and NeoForge
     *   <li>"[12:00:00] [INFO] [FabricLoader/Main]: " while Fabric and Quilt start
     * </ul>
     */
    private static final Pattern HEADER = Pattern.compile("^(?:\\[[^\\]]*\\]\\s*){0,5}?\\[(?:[^\\]]*[/ ])?" + LEVEL
            + "\\](?:(?:\\s*\\[[^\\]]*\\]){0,5}:)? ?");
    /**
     * Minecraft 1.6 and earlier: "2013-10-01 12:00:00 [INFO] ", or without the date in CraftBukkit.
     */
    private static final String OLD_TIME = "^(?:\\d{4}-\\d{2}-\\d{2} )?\\d{2}:\\d{2}:\\d{2} \\[";
    private static final Pattern OLD_HEADER = Pattern.compile(OLD_TIME + LEVEL + "\\] ?");
    /**
     * Problems of the logging itself, for example when Paper starts: "2026-12-25T12:00:00.123Z ServerMain WARN ".
     */
    private static final Pattern STATUS_HEADER = Pattern.compile(
            "^\\d{4}-\\d{2}-\\d{2}[T ]\\d{2}:\\d{2}:\\d{2}[\\w.,:+-]* [^\\[\\]<>:]{1,100}? " + LEVEL + " ");
    private static final Pattern START = Pattern.compile("^\\[|" + OLD_TIME);
    /**
     * Java itself reports errors without time and level, such as "java.lang.OutOfMemoryError: Java heap space".
     */
    private static final Pattern JAVA_ERROR =
            Pattern.compile("^\\s*(?:Caused by: |Suppressed: |[\\w.$]*(?:Exception|Error)(?::|\\s|$))");
    /**
     * The end of a program, which does not belong to the problem before it.
     */
    private static final String JAVA_CRASH = "Exception in thread ";

    /**
     * @param previous the line before, or null
     */
    static ConsoleLine after(ConsoleLine previous, String text) {
        long number = previous == null ? 0 : previous.number + 1;
        Kind open = previous == null ? Kind.OTHER : previous.problem;
        if (text.startsWith("> ")) {
            // A command can appear in the middle of a stack trace.
            return new ConsoleLine(number, text, Header.NONE, Kind.COMMAND, open);
        }
        Matcher header = HEADER.matcher(text);
        if (header.find() || header.usePattern(OLD_HEADER).reset().find()
                || header.usePattern(STATUS_HEADER).reset().find()) {
            Kind kind = kind(header.group(1));
            return new ConsoleLine(
                    number, text, new Header(header.start(1), header.end(1), header.end()), kind,
                    kind == Kind.ERROR || kind == Kind.WARNING ? kind : Kind.OTHER
            );
        }
        boolean continues = open != Kind.OTHER && !START.matcher(text).find() && !text.startsWith(JAVA_CRASH);
        Kind kind = !continues && JAVA_ERROR.matcher(text).find() ? Kind.ERROR : Kind.OTHER;
        return new ConsoleLine(number, text, Header.NONE, kind, continues ? open : kind);
    }

    private static Kind kind(String level) {
        return switch (level) {
            case "ERROR", "FATAL", "SEVERE" -> Kind.ERROR;
            case "WARN", "WARNING" -> Kind.WARNING;
            case "INFO" -> Kind.INFO;
            default -> Kind.DEBUG;
        };
    }

    /**
     * What decides the colors. The lines of a stack trace look like the problem they belong to.
     */
    Kind look() {
        return isProblem() ? problem : kind;
    }

    /**
     * Whether the line is a warning or an error, or belongs to one, such as the lines of a stack trace.
     */
    boolean isProblem() {
        return problem != Kind.OTHER && kind != Kind.COMMAND;
    }

    /**
     * The index of the first line with this number or a higher one. Can be the size of the list.
     */
    static int indexFrom(List<ConsoleLine> lines, long number) {
        int index = Collections.binarySearch(
                lines, new ConsoleLine(number, "", Header.NONE, Kind.OTHER, Kind.OTHER),
                Comparator.comparingLong(ConsoleLine::number)
        );
        return index < 0 ? -index - 1 : index;
    }

    @Override
    public String toString() {
        return text;
    }
}
