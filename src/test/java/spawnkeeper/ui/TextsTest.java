package spawnkeeper.ui;

import org.junit.jupiter.api.Test;
import spawnkeeper.UserException;

import java.util.List;
import java.util.Locale;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

class TextsTest {

    private static final Pattern PLACEHOLDER = Pattern.compile("%[a-z]");

    @Test
    void languagesDefineSameTexts() {
        var english = new Texts("en").bundle();
        var russian = new Texts("ru").bundle();
        for (String key : english.keySet()) {
            assertTrue(russian.keySet().contains(key), key);
            assertEquals(placeholders(english.getString(key)), placeholders(russian.getString(key)), key);
            assertNotEquals("", russian.getString(key), key);
        }
        assertEquals("Остановлен", russian.getString("state.STOPPED"));
        assertEquals(english.keySet(), russian.keySet());
    }

    @Test
    void englishDoesNotDependOnSystemLanguage() {
        Locale previous = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("ru"));
            assertEquals("Stopped", new Texts("en").get("state.STOPPED"));
        } finally {
            Locale.setDefault(previous);
        }
    }

    @Test
    void describesErrors() {
        assertEquals("Java was not found at: /x", new Texts("en").describe(new UserException("error.java.missing", "/x")));
        assertEquals("IOException: 100%", new Texts("en").describe(new java.io.IOException("100%")));
    }

    private static List<String> placeholders(String text) {
        return PLACEHOLDER.matcher(text).results().map(MatchResult::group).toList();
    }

}
