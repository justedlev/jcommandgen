package io.github.justedlev.spawnkeeper.files;

import io.github.justedlev.spawnkeeper.UserException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PropertyRulesTest {

    @Test
    void acceptsLimits() throws UserException {
        accepts("server-port", "1", "25565", "65535");
        accepts("max-players", "0", "20", "2147483647");
        accepts("view-distance", "2", "10", "32");
    }

    @Test
    void rejectsNumbersOutsideLimits() {
        rejects("server-port", 1, 65535, "-1", "0", "65536", "99999999999");
        rejects("max-players", 0, Integer.MAX_VALUE, "-1", "2147483648");
        rejects("view-distance", 2, 32, "-10", "1", "33");
    }

    @Test
    void rejectsText() {
        rejects("server-port", 1, 65535, "", "  ", "abc", "25565a", "25 565", "25565.0", "0x50");
        rejects("max-players", 0, Integer.MAX_VALUE, "", "many");
        rejects("view-distance", 2, 32, "", "ten");
    }

    @Test
    void removesSpacesAroundNumbers() throws UserException {
        assertEquals("25570", PropertyRules.check("server-port", " 25570 "));
        assertEquals("5", PropertyRules.check("max-players", "5\t"));
    }

    @Test
    void leavesUnknownSettingsUnchanged() throws UserException {
        accepts("motd", "", " 99999 ", "abc");
        accepts("rcon.port", "abc");
    }

    private static void accepts(String key, String... values) throws UserException {
        for (String value : values) {
            assertEquals(value, PropertyRules.check(key, value));
        }
    }

    private static void rejects(String key, int min, int max, String... values) {
        for (String value : values) {
            UserException error = assertThrows(UserException.class, () -> PropertyRules.check(key, value), value);
            assertEquals("error.property.range", error.key());
            assertArrayEquals(new Object[]{min, max}, error.arguments());
        }
    }
}
