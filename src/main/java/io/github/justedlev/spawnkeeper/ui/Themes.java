package io.github.justedlev.spawnkeeper.ui;

import io.github.justedlev.spawnkeeper.model.Theme;
import javafx.application.ColorScheme;
import javafx.beans.value.ObservableValue;
import javafx.scene.Parent;
import javafx.stage.Stage;
import javafx.stage.Window;
import javafx.util.Subscription;
import lombok.Getter;

import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * Shows the windows in the chosen theme.
 *
 * <p>A theme is a stylesheet that only contains variables. It must be added to the content of a window and not to its
 * scene, because menus and other popups take the stylesheets from there.
 */
public final class Themes implements AutoCloseable {

    private static final String LIGHT = stylesheet("theme-light.css");
    private static final String DARK = stylesheet("theme-dark.css");

    private final ObservableValue<ColorScheme> system;
    private final Consumer<Theme> save;
    private final Subscription subscription;
    /**
     * The choice of the user.
     */
    @Getter
    private Theme theme;

    /**
     * @param system the colors that the operating system uses
     * @param save   called with a new choice
     */
    public Themes(Theme theme, ObservableValue<ColorScheme> system, Consumer<Theme> save) {
        this.theme = theme;
        this.system = system;
        this.save = save;
        subscription = system.subscribe((old, scheme) -> applyToOpenWindows());
    }

    void choose(Theme chosen) {
        theme = chosen;
        applyToOpenWindows();
        save.accept(chosen);
    }

    /**
     * Call it for each new window after its content is set, and again if the content is replaced.
     */
    public void apply(Stage stage) {
        Parent content = stage.getScene().getRoot();
        ColorScheme scheme = scheme();
        String stylesheet = scheme == ColorScheme.DARK ? DARK : LIGHT;
        // Changed in one step, so the content never has no colors at all.
        content.getStylesheets().setAll(Stream.concat(
                content.getStylesheets().stream().filter(other -> !List.of(LIGHT, DARK).contains(other)),
                Stream.of(stylesheet)
        ).toList());
        // Otherwise a menu that opens before the next frame takes the old colors and keeps them until it is closed.
        content.applyCss();
        TitleBars.setColorScheme(stage, scheme);
    }

    private ColorScheme scheme() {
        return switch (theme) {
            case SYSTEM -> system.getValue();
            case LIGHT -> ColorScheme.LIGHT;
            case DARK -> ColorScheme.DARK;
        };
    }

    private void applyToOpenWindows() {
        Window.getWindows().stream().filter(Stage.class::isInstance).map(Stage.class::cast).forEach(this::apply);
    }

    /**
     * Stops following the operating system.
     */
    @Override
    public void close() {
        subscription.unsubscribe();
    }

    private static String stylesheet(String name) {
        return Themes.class.getResource("/gui/" + name).toExternalForm();
    }
}
