package io.github.justedlev.spawnkeeper.files;

import io.github.justedlev.spawnkeeper.UserException;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.config.plugins.Plugin;
import org.apache.logging.log4j.core.pattern.ConverterKeys;
import org.apache.logging.log4j.core.pattern.LogEventPatternConverter;
import org.apache.logging.log4j.core.pattern.PatternConverter;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.FileSystemException;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.MissingResourceException;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Writes the error of a log entry, as {@code %safeEx} in {@code log4j2-spawnkeeper.xml}. Unlike {@code %ex} of Log4j,
 * it leaves out the messages of errors, because users attach the log to public reports, and a message can contain
 * private data, such as a path or a line of a file. Only messages that are known to be harmless stay.
 *
 * <p>A problem that the user can solve needs no stack trace. Its text key and the place that found it are added to the
 * message.
 */
@Plugin(name = "SafeThrowableConverter", category = PatternConverter.CATEGORY)
@ConverterKeys("safeEx")
public final class SafeThrowableConverter extends LogEventPatternConverter {

    /**
     * The status of a service, or the number that the system gives when a program cannot be started.
     */
    private static final Pattern CODE = Pattern.compile(
            "(?:HTTP \\d{3}|(?:CreateProcess |Exec failed, )?error(?:=|: )\\d{1,5})\\b"
    );
    /**
     * Frequent messages of the operating system.
     */
    private static final Set<String> SYSTEM = Set.of(
            "No space left on device",
            "There is not enough space on the disk", "Input/output error", "Read-only file system",
            "Too many open files", "Connection reset", "Broken pipe"
    );

    private SafeThrowableConverter() {
        super("SafeThrowable", "throwable");
    }

    /**
     * Log4j calls this for each use in a pattern.
     */
    public static SafeThrowableConverter newInstance(String[] options) {
        return new SafeThrowableConverter();
    }

    /**
     * Otherwise Log4j would add the complete error itself.
     */
    @Override
    public boolean handlesThrowable() {
        return true;
    }

    @Override
    public void format(LogEvent event, StringBuilder output) {
        Throwable error = event.getThrown();
        if (error instanceof UserException user) {
            output.append(": ").append(user.key());
            StackTraceElement[] trace = user.getStackTrace();
            if (trace.length > 0) {
                output.append(" (")
                        .append(trace[0].getFileName())
                        .append(':')
                        .append(trace[0].getLineNumber())
                        .append(')');
            }
        } else if (error != null) {
            StringWriter text = new StringWriter();
            copy(error, new IdentityHashMap<>()).printStackTrace(new PrintWriter(text));
            output.append(System.lineSeparator()).append(text.toString().stripTrailing());
        }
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
     * Names an error in one line: its type, and its message only if that cannot contain private data.
     */
    public static String describe(Throwable error) {
        if (error instanceof UserException user) {
            return user.key();
        }
        String type = error.getClass().getName();
        String message = error.getMessage();
        if (message == null) {
            return type;
        }
        return type + harmless(error, message)
                .map(text -> ": " + text.replaceAll("\\p{Cntrl}+", " "))
                .orElse(" (message left out)");
    }

    private static Optional<String> harmless(Throwable error, String message) {
        return switch (error) {
            // The rest of the message is the path.
            case FileSystemException file -> Optional.ofNullable(file.getReason());
            // These describe the code and not the data.
            case NullPointerException e -> Optional.of(message);
            case IndexOutOfBoundsException e -> Optional.of(message);
            case ClassCastException e -> Optional.of(message);
            case MissingResourceException e -> Optional.of(message);
            case NoClassDefFoundError e -> Optional.of(message);
            case OutOfMemoryError e -> Optional.of(message);
            default -> {
                Matcher code = CODE.matcher(message);
                yield code.lookingAt() ? Optional.of(code.group()) : Optional.of(message).filter(SYSTEM::contains);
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
