package io.github.justedlev.spawnkeeper.files;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.MalformedInputException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/**
 * Edits a Java properties file while keeping its comments, order, and unknown keys.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class PropertiesFile {

    /**
     * Returns the values in file order, or an empty map if the file does not exist.
     */
    public static Map<String, String> read(Path file) throws IOException {
        Map<String, String> values = new LinkedHashMap<>();
        for (String line : readLines(file)) {
            values.putAll(parse(line));
        }
        return values;
    }

    /**
     * Sets the given values, adding keys that are missing.
     */
    public static void update(Path file, Map<String, String> changes) throws IOException {
        Map<String, String> remaining = new LinkedHashMap<>(changes);
        List<String> result = new ArrayList<>();
        for (String line : readLines(file)) {
            String key = parse(line).keySet().stream().findFirst().orElse(null);
            if (key == null || !changes.containsKey(key)) {
                result.add(line);
            } else if (remaining.containsKey(key)) {
                result.add(format(key, remaining.remove(key)));
            }
            // Otherwise the line repeats a key that was already written.
        }
        remaining.forEach((key, value) -> result.add(format(key, value)));
        SafeFiles.write(file, (String.join("\n", result) + "\n").getBytes(StandardCharsets.UTF_8));
    }

    private static List<String> readLines(Path file) throws IOException {
        if (!Files.exists(file)) {
            return List.of();
        }
        List<String> physical;
        try {
            physical = Files.readAllLines(file, StandardCharsets.UTF_8);
        } catch (MalformedInputException e) {
            // Older servers write ISO-8859-1.
            physical = Files.readAllLines(file, StandardCharsets.ISO_8859_1);
        }
        return joinContinuations(physical);
    }

    private static List<String> joinContinuations(List<String> physical) {
        List<String> logical = new ArrayList<>();
        StringBuilder current = null;
        for (String line : physical) {
            current = current == null ? new StringBuilder(line) : current.append('\n').append(line);
            String start = current.toString().stripLeading();
            boolean comment = start.startsWith("#") || start.startsWith("!");
            int slashes = 0;
            while (slashes < line.length() && line.charAt(line.length() - 1 - slashes) == '\\') {
                slashes++;
            }
            if (comment || slashes % 2 == 0) {
                logical.add(current.toString());
                current = null;
            }
        }
        if (current != null) {
            logical.add(current.toString());
        }
        return logical;
    }

    private static Map<String, String> parse(String line) throws IOException {
        Properties properties = new Properties();
        try {
            properties.load(new StringReader(line));
        } catch (IllegalArgumentException e) {
            throw new IOException("Malformed line: " + line, e);
        }
        Map<String, String> result = new LinkedHashMap<>();
        properties.stringPropertyNames().forEach(key -> result.put(key, properties.getProperty(key)));
        return result;
    }

    private static String format(String key, String value) {
        return escape(key, true) + "=" + escape(value, false);
    }

    /**
     * Escapes everything outside ASCII, which every server version reads correctly.
     */
    private static String escape(String text, boolean key) {
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\\') {
                result.append("\\\\");
            } else if (c == '\n') {
                result.append("\\n");
            } else if (c < ' ' || c > '~') {
                result.append(String.format("\\u%04X", (int) c));
            } else if ((c == ' ' && (key || i == 0)) || (key && "=:#!".indexOf(c) >= 0)) {
                result.append('\\').append(c);
            } else {
                result.append(c);
            }
        }
        return result.toString();
    }
}
