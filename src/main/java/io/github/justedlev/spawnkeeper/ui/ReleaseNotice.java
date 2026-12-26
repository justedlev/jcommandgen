package io.github.justedlev.spawnkeeper.ui;

import io.github.justedlev.spawnkeeper.download.ReleaseCheck;
import javafx.beans.property.ReadOnlyStringProperty;
import javafx.beans.property.ReadOnlyStringWrapper;

import java.util.function.Consumer;

/**
 * Looks for a newer version once per start, if the user allows it. It outlives the window, so changing the language
 * does not repeat the check. Use it only on the JavaFX thread.
 */
public final class ReleaseNotice {

    private final ReleaseCheck check;
    private final Background background;
    private final Consumer<Boolean> save;
    private final ReadOnlyStringWrapper newVersion = new ReadOnlyStringWrapper();
    private boolean enabled;
    private boolean started;
    private String found;

    /**
     * @param save saves the choice of the user
     */
    public ReleaseNotice(ReleaseCheck check, Background background, boolean enabled, Consumer<Boolean> save) {
        this.check = check;
        this.background = background;
        this.enabled = enabled;
        this.save = save;
    }

    /**
     * The version of this build, or null: only the packaged jar file knows it.
     */
    static String currentVersion() {
        return ReleaseNotice.class.getPackage().getImplementationVersion();
    }

    /**
     * The newer version to tell the user about, or null.
     */
    ReadOnlyStringProperty newVersion() {
        return newVersion.getReadOnlyProperty();
    }

    boolean isEnabled() {
        return enabled;
    }

    void setEnabled(boolean enabled) {
        this.enabled = enabled;
        save.accept(enabled);
        update();
        start();
    }

    /**
     * Checks in the background, unless this is turned off or has already been done.
     */
    void start() {
        if (!enabled || started) {
            return;
        }
        started = true;
        background.run(
                () -> check.newerThan(currentVersion()), version -> {
                    found = version.orElse(null);
                    update();
                }, error -> {
                    // Being offline is normal, and the check is not important enough to interrupt the user.
                }
        );
    }

    private void update() {
        newVersion.set(enabled ? found : null);
    }
}
