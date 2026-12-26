package io.github.justedlev.spawnkeeper.model;

import io.github.justedlev.spawnkeeper.UserException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ArgumentsTest {

    @Test
    void splitsAtSpacesOutsideQuotes() throws Exception {
        assertEquals(List.of(), Arguments.split(" \t "));
        assertEquals(List.of("-a", "-b", "c"), Arguments.split("  -a \t -b c "));
        assertEquals(List.of("-Da=b c", "d  e", "", "f"), Arguments.split("-Da=\"b c\" \"d  e\" \"\" f"));
        assertEquals(List.of("ab c"), Arguments.split("a\"b c\""));
    }

    @Test
    void keepsOtherCharactersLiterally() throws Exception {
        assertEquals(
                List.of("C:\\dir\\", "it's", "$HOME", "%PATH%", "a&b", "мир"),
                Arguments.split("\"C:\\dir\\\" it's $HOME %PATH% a&b мир")
        );
    }

    @Test
    void reportsWhereAnUnclosedQuoteStarts() {
        UserException error = assertThrows(UserException.class, () -> Arguments.split("\"a b\" -c=\"d e"));
        assertEquals("error.arguments.quote", error.key());
        assertArrayEquals(new Object[]{"\"d e"}, error.arguments());
    }

    @ParameterizedTest
    @ValueSource(strings = {"a\nb", "\"a\r\nb\"", "\"a\u001A\"", "a\0"})
    void rejectsControlCharacters(String line) {
        assertEquals(
                "error.arguments.control",
                assertThrows(UserException.class, () -> Arguments.split(line)).key()
        );
    }
}
