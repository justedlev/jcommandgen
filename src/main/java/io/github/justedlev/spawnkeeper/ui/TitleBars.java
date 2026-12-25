package io.github.justedlev.spawnkeeper.ui;

import javafx.application.ColorScheme;
import javafx.application.ConditionalFeature;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.layout.HeaderBar;
import javafx.scene.layout.HeaderDragType;
import javafx.stage.Stage;
import javafx.stage.StageStyle;

/**
 * Lets windows draw their own title bar, so that it has the colors of the application.
 *
 * <p>The system still provides the window buttons, the shadow, and resizing. Where it does not support this, windows
 * keep the title bar of the system.
 */
public final class TitleBars {

    /** Fits the menu button of the main window with a small margin. */
    private static final double MAIN_HEIGHT = 40;

    private TitleBars() {
    }

    /** The content of the window must have a {@link HeaderBar} at the top. Otherwise users cannot move the window. */
    public static void extend(Stage stage) {
        stage.initStyle(StageStyle.EXTENDED);
        useDarkButtons(stage);
        HeaderBar.setSystemButtonHeight(stage, MAIN_HEIGHT);
    }

    static void extend(Dialog<?> dialog) {
        if (!Platform.isSupported(ConditionalFeature.EXTENDED_WINDOW)) {
            // The system already shows the title.
            return;
        }
        dialog.initStyle(StageStyle.EXTENDED);
        useDarkButtons((Stage) dialog.getDialogPane().getScene().getWindow());

        Label title = new Label();
        title.textProperty().bind(dialog.titleProperty());
        // Only the background of a header bar moves the window by default.
        HeaderBar.setDragType(title, HeaderDragType.DRAGGABLE);
        HeaderBar.setAlignment(title, Pos.CENTER_LEFT);
        HeaderBar.setMargin(title, new Insets(0, 16, 0, 16));
        HeaderBar bar = new HeaderBar();
        bar.getStyleClass().add("title-bar");
        bar.setCenter(title);
        dialog.getDialogPane().setHeaderBar(bar);
    }

    /** Otherwise the buttons follow the system, and are dark on dark if it uses light colors. */
    private static void useDarkButtons(Stage stage) {
        HeaderBar.setSystemColorScheme(stage, ColorScheme.DARK);
    }

}
