package io.github.justedlev.spawnkeeper.ui;

import org.junit.jupiter.api.Test;

import java.util.OptionalDouble;
import java.util.OptionalLong;

import static org.junit.jupiter.api.Assertions.assertEquals;

class UsageTextsTest {

    private final UsageTexts english = new UsageTexts(new Texts("en"));
    private final UsageTexts russian = new UsageTexts(new Texts("ru"));

    @Test
    void formatsInSelectedLanguage() {
        assertEquals("12.3%", english.cpu(OptionalDouble.of(0.1234)));
        assertEquals("12,3%", russian.cpu(OptionalDouble.of(0.1234)));
        assertEquals("1536 / 4096 MB", english.memory(OptionalLong.of(1536L * 1024 * 1024), 4096));
        assertEquals("1536 / 4096 МБ", russian.memory(OptionalLong.of(1536L * 1024 * 1024), 4096));
    }

    @Test
    void choosesUnitOfSpeed() {
        assertEquals("0 KB/s", english.speed(OptionalDouble.of(0)));
        assertEquals("1023 KB/s", english.speed(OptionalDouble.of(1023 * 1024)));
        assertEquals("1.0 MB/s", english.speed(OptionalDouble.of(1024 * 1024 - 1)));
        assertEquals("2,5 МБ/с", russian.speed(OptionalDouble.of(2.5 * 1024 * 1024)));
    }

    @Test
    void choosesUnitOfSize() {
        long mb = 1024 * 1024;
        assertEquals("0.0 MB", english.size(OptionalLong.of(0)));
        assertEquals("1023.0 MB", english.size(OptionalLong.of(1023 * mb)));
        assertEquals("1.0 GB", english.size(OptionalLong.of(1024 * mb)));
        assertEquals("2,5 ГБ", russian.size(OptionalLong.of(2560 * mb)));
    }

    @Test
    void showsDashForUnknownValues() {
        assertEquals("\u2013", english.cpu(OptionalDouble.empty()));
        assertEquals("\u2013", english.speed(OptionalDouble.empty()));
        assertEquals("\u2013", english.size(OptionalLong.empty()));
        assertEquals("\u2013 / 4096 MB", english.memory(OptionalLong.empty(), 4096));
    }
}
