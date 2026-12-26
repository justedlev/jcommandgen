package io.github.justedlev.spawnkeeper.files;

import io.github.justedlev.spawnkeeper.UserException;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.util.Map;

/**
 * Checks the values of known numeric settings in {@code server.properties}. The server does not report wrong
 * values clearly: it replaces text with the default and moves a view distance into the range it supports.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class PropertyRules {

    private static final Map<String, Range> RANGES = Map.of(
            // The server accepts port 0, but then listens on a random port.
            "server-port", new Range(1, 65535),
            "max-players", new Range(0, Integer.MAX_VALUE),
            "view-distance", new Range(2, 32)
    );

    /**
     * Returns the value to save. Spaces around a known number are removed, because the server would use the default
     * instead of a number that ends with a space. Unknown settings are returned as they are.
     */
    public static String check(String key, String value) throws UserException {
        Range range = RANGES.get(key);
        if (range == null) {
            return value;
        }
        String number = value.strip();
        try {
            int parsed = Integer.parseInt(number);
            if (parsed >= range.min() && parsed <= range.max()) {
                return number;
            }
        } catch (NumberFormatException e) {
            // Text and numbers that are too large get the same explanation.
        }
        throw new UserException("error.property.range", range.min(), range.max());
    }

    private record Range(int min, int max) {
    }
}
