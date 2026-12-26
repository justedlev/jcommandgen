package io.github.justedlev.spawnkeeper.files;

import io.github.justedlev.spawnkeeper.UserException;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.FileSystemException;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.IdentityHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.MissingResourceException;
import java.util.Set;
import java.util.logging.Formatter;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Writes lines like the default console pattern of Spring Boot, which is this one without colors:
 *
 * <pre>%d{yyyy-MM-dd'T'HH:mm:ss.SSSXXX} %5p ${PID} --- [name] [%15.15t] %-40.40logger{39} : %m%n%wEx</pre>
 *
 * <p>There is one difference: messages of errors are left out, because they can contain private data, such as a path
 * or a line of a file. Only messages that are known to be harmless stay.
 */
final class LogFormatter extends Formatter {

    private static final String APPLICATION = "spawnkeeper";
    private static final DateTimeFormatter TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSXXX", Locale.ROOT);
    private static final int THREAD_LENGTH = 15;
    private static final int LOGGER_LENGTH = 40;

    /**
     * The status of a service, or the number that the system gives when a program cannot be started.
     */
    private static final Pattern CODE = Pattern.compile(
            "(?:HTTP \\d{3}|(?:CreateProcess |Exec failed, )?error(?:=|: )\\d{1,5})\\b");
    /**
     * Frequent messages of the operating system.
     */
    private static final Set<String> SYSTEM = Set.of(
            "No space left on device",
            "There is not enough space on the disk", "Input/output error", "Read-only file system",
            "Too many open files", "Connection reset", "Broken pipe"
    );

    private final long processId = ProcessHandle.current().pid();

    @Override
    public String format(LogRecord entry) {
        // The record knows only the number of the thread. Handlers are called on the thread that logs.
        String thread = Thread.currentThread().getName();
        String line = String.format(
                Locale.ROOT, "%s %5s %d --- [%s] [%15s] %-40s : %s%n",
                TIME.format(entry.getInstant().atZone(ZoneId.systemDefault())), level(entry.getLevel()), processId,
                APPLICATION, end(thread, THREAD_LENGTH),
                end(abbreviate(entry.getLoggerName(), LOGGER_LENGTH - 1), LOGGER_LENGTH),
                clean(entry.getMessage())
        );
        return entry.getThrown() == null ? line : line + trace(entry.getThrown());
    }

    private static String level(Level level) {
        int value = level.intValue();
        return value >= Level.SEVERE.intValue() ? "ERROR" : value >= Level.WARNING.intValue() ? "WARN"
                : value >= Level.INFO.intValue() ? "INFO" : "DEBUG";
    }

    /**
     * Text that is too long loses its beginning, as in Logback.
     */
    private static String end(String text, int length) {
        return text.substring(Math.max(0, text.length() - length));
    }

    /**
     * Shortens packages to their first letter, from the left, until the name fits. The name of the class stays complete.
     * This is what {@code %logger{39}} does in Logback, which also shortens a name that has exactly the given length.
     */
    static String abbreviate(String name, int limit) {
        int classStart = name.lastIndexOf('.');
        if (name.length() < limit || classStart < 0) {
            return name;
        }
        StringBuilder result = new StringBuilder(name);
        int position = 0;
        int excess = name.length() - limit;
        do {
            int end = result.indexOf(".", position);
            int removed = end - position - 1;
            result.delete(position + 1, end);
            excess -= removed;
            classStart -= removed;
            position += 2;
        } while (excess > 0 && position < classStart);
        return result.toString();
    }

    /**
     * Further lines are indented, so that no text can look like an entry of its own.
     */
    private static String clean(String message) {
        return String.valueOf(message).replaceAll("\\R", "\n").replaceAll("[\\p{Cntrl}&&[^\n\t]]", "")
                .replace("\n", System.lineSeparator() + "\t");
    }

    /**
     * Spring Boot puts an empty line before and after the stack trace.
     */
    private static String trace(Throwable error) {
        StringWriter text = new StringWriter();
        PrintWriter writer = new PrintWriter(text);
        writer.println();
        copy(error, new IdentityHashMap<>()).printStackTrace(writer);
        writer.println();
        return text.toString();
    }

    private static Trace copy(Throwable error, Map<Throwable, Trace> known) {
        Trace existing = known.get(error);
        if (existing != null) {
            return existing;
        }
        Trace copy = new Trace(describe(error));
        known.put(error, copy);
        copy.setStackTrace(error.getStackTrace());
        if (error.getCause() != null) {
            copy.initCause(copy(error.getCause(), known));
        }
        for (Throwable suppressed : error.getSuppressed()) {
            copy.addSuppressed(copy(suppressed, known));
        }
        return copy;
    }

    /**
     * Returns the type of the error, and its message only if that cannot contain private data.
     */
    static String describe(Throwable error) {
        String type = error.getClass().getName();
        String message = error.getMessage();
        if (message == null) {
            return type;
        }
        String harmless = harmless(error, message);
        return type + (harmless == null ? " (message left out)" : ": " + clean(harmless));
    }

    private static String harmless(Throwable error, String message) {
        return switch (error) {
            case UserException user -> user.key();
            // The rest of the message is the path.
            case FileSystemException file -> file.getReason();
            // These describe the code and not the data.
            case NullPointerException e -> message;
            case IndexOutOfBoundsException e -> message;
            case ClassCastException e -> message;
            case MissingResourceException e -> message;
            case NoClassDefFoundError e -> message;
            case OutOfMemoryError e -> message;
            default -> {
                Matcher code = CODE.matcher(message);
                yield code.lookingAt() ? code.group() : SYSTEM.contains(message) ? message : null;
            }
        };
    }

    /**
     * Has the same stack trace as an error, but another description. Java prints the trace in its usual form.
     */
    private static final class Trace extends Throwable {

        private final String description;

        private Trace(String description) {
            this.description = description;
        }

        @Override
        public synchronized Throwable fillInStackTrace() {
            return this;
        }

        @Override
        public String toString() {
            return description;
        }
    }
}
