package io.github.justedlev.spawnkeeper.ui;

import io.github.justedlev.spawnkeeper.UserException;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class TextsTest {

    private static final Pattern PLACEHOLDER = Pattern.compile("%[a-z]");

    @Test
    void languagesDefineSameTexts() {
        var english = new Texts("en").bundle();
        for (String code : Texts.languages().keySet()) {
            var translated = new Texts(code).bundle();
            assertEquals(code.equals("en") ? "" : code, translated.getLocale().toLanguageTag().replace("und", ""));
            for (String key : english.keySet()) {
                assertEquals(placeholders(english.getString(key)), placeholders(translated.getString(key)), key);
                assertNotEquals("", translated.getString(key), key);
            }
            // Texts missing in a file appear in English, so compare the keys of the file itself.
            assertEquals(english.keySet(), ownKeys(code), code);
        }
        assertEquals("Остановлен", new Texts("ru").get("state.STOPPED"));
    }

    @Test
    void findsLanguages() {
        assertEquals("English", Texts.languages().get("en"));
        assertEquals("Русский", Texts.languages().get("ru"));
        assertEquals("ru", new Texts("ru-RU").language());
        assertEquals("en", new Texts("xx").language());
        assertEquals("en", new Texts(null).language());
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
        assertEquals(
                "Java was not found at: /x",
                new Texts("en").describe(new UserException("error.java.missing", "/x"))
        );
        assertEquals("IOException: 100%", new Texts("en").describe(new java.io.IOException("100%")));
    }

    private static Set<String> ownKeys(String code) {
        String suffix = code.equals("en") ? "" : "_" + code.replace('-', '_');
        Properties file = new Properties();
        try (var input = TextsTest.class.getResourceAsStream("/i18n/messages" + suffix + ".properties")) {
            file.load(new InputStreamReader(input, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return file.stringPropertyNames();
    }

    private static List<String> placeholders(String text) {
        return PLACEHOLDER.matcher(text).results().map(MatchResult::group).toList();
    }
}
