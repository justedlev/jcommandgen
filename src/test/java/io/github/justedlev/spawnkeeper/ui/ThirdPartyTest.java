package io.github.justedlev.spawnkeeper.ui;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ThirdPartyTest {

    @Test
    void readsMavenList() {
        List<ThirdParty.Component> components = ThirdParty.parse("""
                
                The following files have been resolved:
                   com.example:unknown:jar:1.0:runtime
                   org.openjfx:javafx-base:jar:21.0.1:compile -- module javafx.baseEmpty [auto]
                   org.openjfx:javafx-base:jar:linux:21.0.1:compile -- module javafx.base
                """);
        assertEquals(2, components.size());
        assertEquals("", components.get(0).license());
        assertEquals("JavaFX", components.get(1).name());
        assertEquals(List.of("javafx-base 21.0.1"), components.get(1).libraries());
    }

    @Test
    void everyLibraryHasLicense() {
        List<ThirdParty.Component> components = ThirdParty.components();
        assertTrue(components.stream().anyMatch(component -> !component.libraries().isEmpty()));
        for (ThirdParty.Component component : components) {
            assertNotEquals("", component.license(), component.name());
            if (component.noteKey() != null) {
                assertTrue(new Texts("en").bundle().containsKey(component.noteKey()));
            }
        }
    }
}
