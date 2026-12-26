package io.github.justedlev.spawnkeeper.ui;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JavaFxExtensionTest {

    @Test
    void runsWithDisplay() {
        assertFalse(JavaFxExtension.evaluate("Linux", Map.of("DISPLAY", ":0")).isDisabled());
        assertFalse(JavaFxExtension.evaluate("Linux", Map.of("DISPLAY", ":0", "CI", "true")).isDisabled());
        assertFalse(JavaFxExtension.evaluate("Windows 11", Map.of("CI", "true")).isDisabled());
    }

    @Test
    void skipsWithoutDisplayButFailsInCi() {
        assertTrue(JavaFxExtension.evaluate("Linux", Map.of()).isDisabled());
        assertTrue(JavaFxExtension.evaluate("Linux", Map.of("DISPLAY", "")).isDisabled());
        assertThrows(IllegalStateException.class, () -> JavaFxExtension.evaluate("Linux", Map.of("CI", "true")));
    }
}
