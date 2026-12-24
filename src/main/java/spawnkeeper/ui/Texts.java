package spawnkeeper.ui;

import spawnkeeper.UserException;

import java.util.Locale;
import java.util.ResourceBundle;

/** User interface texts in the selected language. */
public final class Texts {

    private final String language;
    private final ResourceBundle bundle;

    public Texts(String language) {
        this.language = "ru".equals(language) ? "ru" : "en";
        // Without this control, English would fall back to the language of the operating system.
        bundle = ResourceBundle.getBundle("i18n.messages", Locale.forLanguageTag(this.language),
                ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES));
    }

    public String language() {
        return language;
    }

    public ResourceBundle bundle() {
        return bundle;
    }

    public String get(String key, Object... arguments) {
        return arguments.length == 0 ? bundle.getString(key) : String.format(bundle.getString(key), arguments);
    }

    public String describe(Throwable error) {
        if (error instanceof UserException user) {
            return get(user.key(), user.arguments());
        }
        String type = error.getClass().getSimpleName();
        return get("error.unexpected", error.getMessage() == null ? type : type + ": " + error.getMessage());
    }

}
