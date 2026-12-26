package io.github.justedlev.spawnkeeper.ui;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Writes memory limits in readable units without rounding them, and reads what users type.
 */
final class MemorySize {

    private static final int MB_PER_GB = 1024;
    private static final Pattern TYPED = Pattern.compile("(\\d{1,9}(?:[.,]\\d{1,9})?)\\s*(\\D*)");
    private static final BigDecimal LARGEST = BigDecimal.valueOf(Integer.MAX_VALUE);

    private final Texts texts;
    private final Locale locale;

    MemorySize(Texts texts) {
        this.texts = texts;
        locale = Locale.forLanguageTag(texts.language());
    }

    /**
     * Uses gigabytes only for whole and half ones, so {@link #parse} returns the same number.
     */
    String format(int megabytes) {
        if (megabytes < MB_PER_GB || megabytes % (MB_PER_GB / 2) != 0) {
            return texts.get("unit.mb", megabytes);
        }
        double gigabytes = (double) megabytes / MB_PER_GB;
        return texts.get("unit.gb", String.format(locale, megabytes % MB_PER_GB == 0 ? "%.0f" : "%.1f", gigabytes));
    }

    /**
     * Returns megabytes, or empty if the text is not a size. A number without a unit is in megabytes. The English units
     * work in every language. Gigabytes are rounded to whole megabytes, because 1.3 GB is not a whole number of them.
     */
    Optional<Integer> parse(String text) {
        return Optional.of(TYPED.matcher(text.strip()))
                .filter(Matcher::matches)
                .flatMap(typed -> megabytes(new BigDecimal(typed.group(1).replace(',', '.')), typed.group(2)))
                .filter(megabytes -> megabytes.scale() <= 0)
                .filter(megabytes -> megabytes.compareTo(LARGEST) <= 0)
                .map(BigDecimal::intValueExact);
    }

    /**
     * Returns empty if the unit is unknown. Only a number that was typed in megabytes can still have decimal places.
     */
    private Optional<BigDecimal> megabytes(BigDecimal number, String unit) {
        if (isUnit(unit, "unit.gb", "GB")) {
            return Optional.of(number.multiply(BigDecimal.valueOf(MB_PER_GB)).setScale(0, RoundingMode.HALF_UP));
        }
        if (unit.isEmpty() || isUnit(unit, "unit.mb", "MB")) {
            return Optional.of(number.stripTrailingZeros());
        }
        return Optional.empty();
    }

    private boolean isUnit(String unit, String key, String english) {
        return unit.equalsIgnoreCase(texts.get(key, "").strip()) || unit.equalsIgnoreCase(english);
    }
}
