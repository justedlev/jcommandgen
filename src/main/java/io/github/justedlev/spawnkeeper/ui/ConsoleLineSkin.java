package io.github.justedlev.spawnkeeper.ui;

import javafx.scene.Node;
import javafx.scene.control.ListCell;
import javafx.scene.control.skin.ListCellSkin;

/**
 * Shows a {@link ConsoleText} instead of the single text of a cell, which can only have one color.
 */
final class ConsoleLineSkin extends ListCellSkin<ConsoleLine> {

    private final ConsoleText text;
    private final Node marks;

    /**
     * @param marks is behind the text
     */
    ConsoleLineSkin(ListCell<ConsoleLine> cell, ConsoleText text, Node marks) {
        // The parent class already adds the children.
        this.text = text;
        this.marks = marks;
        super(cell);
    }

    @Override
    protected void updateChildren() {
        getChildren().setAll(marks, text);
    }

    @Override
    protected double computePrefWidth(double height, double top, double right, double bottom, double left) {
        return left + snapSizeX(text.prefWidth(-1)) + right;
    }

    @Override
    protected double computePrefHeight(double width, double top, double right, double bottom, double left) {
        boolean wrap = getSkinnable().isWrapText() && width >= 0;
        return top + snapSizeY(text.prefHeight(wrap ? Math.max(0, width - left - right) : -1)) + bottom;
    }

    @Override
    protected void layoutChildren(double x, double y, double width, double height) {
        // A text that does not wrap must not become narrower than itself.
        text.resizeRelocate(
                x, y, getSkinnable().isWrapText() ? width : Math.max(width, snapSizeX(text.prefWidth(-1))),
                height
        );
    }
}
