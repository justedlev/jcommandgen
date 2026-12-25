package io.github.justedlev.spawnkeeper.ui;

import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;

/**
 * A line of the console.
 *
 * @param number      grows with each line, so lines with the same text differ
 * @param problemOpen whether this line, or the last one before a command, is part of a warning or an error. It
 *                    continues with the next lines if they have no time and level of their own.
 */
record ConsoleLine(long number, String text, Kind kind, boolean problemOpen) {

    enum Kind { COMMAND, ERROR, WARNING, OTHER }

    // Only the brackets at the start count, because players can write the others in the chat.
    private static final String LEVEL = "^(?:\\[[^\\]]*\\]\\s*)*?\\[[^\\]]*";
    /** Minecraft 1.6 and earlier: "2013-10-01 12:00:00 [INFO] ", or without the date in CraftBukkit. */
    private static final String OLD_TIME = "^(?:\\d{4}-\\d{2}-\\d{2} )?\\d{2}:\\d{2}:\\d{2} \\[";
    private static final Pattern START = Pattern.compile("^\\[|" + OLD_TIME);
    private static final Pattern ERROR = Pattern.compile(LEVEL + "(?:ERROR|FATAL)\\]|" + OLD_TIME + "SEVERE\\]");
    private static final Pattern WARNING = Pattern.compile(LEVEL + "WARN\\]|" + OLD_TIME + "WARNING\\]");
    /** Java itself reports errors without time and level, such as "java.lang.OutOfMemoryError: Java heap space". */
    private static final Pattern JAVA_ERROR = Pattern.compile("^(?:[\\w.$]+|Caused by: .*|Error: .*)?Error(?::|$)");

    /** @param previous the line before, or null */
    static ConsoleLine after(ConsoleLine previous, String text) {
        Kind kind = kind(text);
        boolean open = previous != null && previous.problemOpen;
        boolean problem = switch (kind) {
            case ERROR, WARNING -> true;
            // A command can appear in the middle of a stack trace.
            case COMMAND -> open;
            case OTHER -> open && !START.matcher(text).find();
        };
        return new ConsoleLine(previous == null ? 0 : previous.number + 1, text, kind, problem);
    }

    private static Kind kind(String text) {
        if (text.startsWith("> ")) {
            return Kind.COMMAND;
        } else if (ERROR.matcher(text).find() || text.contains("Exception") || JAVA_ERROR.matcher(text).find()) {
            return Kind.ERROR;
        }
        return WARNING.matcher(text).find() ? Kind.WARNING : Kind.OTHER;
    }

    /** Whether the line is a warning or an error, or belongs to one, such as the lines of a stack trace. */
    boolean isProblem() {
        return problemOpen && kind != Kind.COMMAND;
    }

    /** The index of the first line with this number or a higher one. Can be the size of the list. */
    static int indexFrom(List<ConsoleLine> lines, long number) {
        int index = Collections.binarySearch(lines, new ConsoleLine(number, "", Kind.OTHER, false),
                Comparator.comparingLong(ConsoleLine::number));
        return index < 0 ? -index - 1 : index;
    }

    @Override
    public String toString() {
        return text;
    }

}
