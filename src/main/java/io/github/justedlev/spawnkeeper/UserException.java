package io.github.justedlev.spawnkeeper;

/**
 * A failure that is shown to the user. The key refers to a text in the {@code i18n} resource bundle.
 */
public class UserException extends Exception {

    private final String key;
    private final transient Object[] arguments;

    public UserException(String key, Object... arguments) {
        super(key);
        this.key = key;
        this.arguments = arguments;
    }

    public String key() {
        return key;
    }

    public Object[] arguments() {
        return arguments == null ? new Object[0] : arguments.clone();
    }
}
