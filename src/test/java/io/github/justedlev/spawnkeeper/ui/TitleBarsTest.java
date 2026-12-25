package io.github.justedlev.spawnkeeper.ui;

import javafx.application.ConditionalFeature;
import javafx.application.Platform;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.layout.HeaderBar;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;

import static org.junit.jupiter.api.Assertions.*;

@ExtendWith(JavaFxExtension.class)
@Timeout(60)
class TitleBarsTest {

    @Test
    void showsTitleOfDialogOnce() throws Exception {
        TestWindow.onInterface(() -> {
            Dialog<Void> dialog = new Dialog<>();
            dialog.setTitle("Before");
            new Dialogs(null, new Texts("en")).style(dialog);
            dialog.setTitle("After");

            Stage stage = (Stage) dialog.getDialogPane().getScene().getWindow();
            HeaderBar bar = dialog.getDialogPane().getHeaderBar();
            if (Platform.isSupported(ConditionalFeature.EXTENDED_WINDOW)) {
                assertEquals(StageStyle.EXTENDED, stage.getStyle());
                assertEquals("After", assertInstanceOf(Label.class, bar.getCenter()).getText());
            } else {
                assertEquals(StageStyle.DECORATED, stage.getStyle());
                assertNull(bar);
            }
            return null;
        });
    }

}
