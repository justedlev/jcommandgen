package io.github.justedlev.spawnkeeper.ui;

import javafx.scene.text.Text;
import javafx.scene.text.TextFlow;

import java.util.List;

/**
 * The text of a line of the console, whose parts can have different colors.
 *
 * <p>The parts stay the same when the line changes, because new ones would have no font until the styles are applied,
 * and the list measures the line before that.
 */
final class ConsoleText extends TextFlow {

    private final Text beforeLevel = part("console-source");
    private final Text level = part("console-level");
    private final Text afterLevel = part("console-source");
    private final Text message = part("console-message");

    ConsoleText() {
        getChildren().addAll(beforeLevel, level, afterLevel, message);
    }

    private static Text part(String styleClass) {
        Text part = new Text();
        part.getStyleClass().add(styleClass);
        return part;
    }

    /**
     * @param line null shows nothing
     */
    void show(ConsoleLine line) {
        String text = line == null ? "" : line.text();
        ConsoleLine.Header header = line == null ? ConsoleLine.Header.NONE : line.header();
        beforeLevel.setText(text.substring(0, header.levelStart()));
        level.setText(text.substring(header.levelStart(), header.levelEnd()));
        afterLevel.setText(text.substring(header.levelEnd(), header.end()));
        message.setText(text.substring(header.end()));
        // With several empty parts in a row, JavaFX draws the first character of the line in the color of one of them.
        // The message stays, because an empty line needs a height.
        List.of(beforeLevel, level, afterLevel).forEach(part -> part.setManaged(header != ConsoleLine.Header.NONE));
    }
}
