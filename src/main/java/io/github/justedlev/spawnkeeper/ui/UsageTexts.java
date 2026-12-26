package io.github.justedlev.spawnkeeper.ui;

import java.util.Locale;
import java.util.OptionalDouble;
import java.util.OptionalLong;

/**
 * Formats the resource usage of a server. Unknown values are shown as a dash.
 */
final class UsageTexts {

    private static final String UNKNOWN = "\u2013";
    private static final int KB = 1024;
    private static final int MB = 1024 * KB;

    private final Texts texts;
    private final Locale locale;

    UsageTexts(Texts texts) {
        this.texts = texts;
        locale = Locale.forLanguageTag(texts.language());
    }

    /**
     * @param share from 0 to 1
     */
    String cpu(OptionalDouble share) {
        return share.isEmpty() ? UNKNOWN : String.format(locale, "%.1f%%", share.getAsDouble() * 100);
    }

    String memory(OptionalLong bytes, int maximumMb) {
        String used = bytes.isEmpty() ? UNKNOWN : String.valueOf(Math.round((double) bytes.getAsLong() / MB));
        return texts.get("unit.mb", used + " / " + maximumMb);
    }

    /**
     * Uses gigabytes for large sizes, because worlds can have any size.
     */
    String size(OptionalLong bytes) {
        if (bytes.isEmpty()) {
            return UNKNOWN;
        }
        double megabytes = (double) bytes.getAsLong() / MB;
        return megabytes < KB ? texts.get("unit.mb", String.format(locale, "%.1f", megabytes))
                : texts.get("unit.gb", String.format(locale, "%.1f", megabytes / KB));
    }

    String speed(OptionalDouble bytesPerSecond) {
        if (bytesPerSecond.isEmpty()) {
            return UNKNOWN;
        }
        long kilobytes = Math.round(bytesPerSecond.getAsDouble() / KB);
        return kilobytes < KB ? texts.get("unit.kb-per-second", kilobytes)
                : texts.get("unit.mb-per-second", String.format(locale, "%.1f", bytesPerSecond.getAsDouble() / MB));
    }
}
