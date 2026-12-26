package io.github.justedlev.spawnkeeper.ui;

import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.scene.Node;
import javafx.scene.control.ButtonBase;
import javafx.scene.layout.Region;

/**
 * The upper part of a button, which stands above its base. The button itself is the base and never moves.
 *
 * <p>The stylesheet moves the face, and the text and the icon follow it. Only the drawing moves, not the layout, so
 * nothing around the button changes its place.
 */
final class ButtonFace extends Region {

    private final ObservableList<Node> children;
    private final ListChangeListener<Node> follow = change -> {
        while (change.next()) {
            change.getRemoved().forEach(this::release);
            change.getAddedSubList().forEach(this::carry);
        }
    };

    /**
     * @param children the parts that the skin of the button shows
     */
    ButtonFace(ObservableList<Node> children) {
        this.children = children;
        getStyleClass().add("button-face");
        setManaged(false);
        // The mouse must only see the base. Otherwise the button could move away from the mouse pointer.
        setMouseTransparent(true);
        children.forEach(this::carry);
        children.addListener(follow);
        addBehindContent();
    }

    /**
     * Call it after the skin has replaced its parts.
     */
    void addBehindContent() {
        if (!children.contains(this)) {
            children.addFirst(this);
        }
    }

    void cover(ButtonBase button) {
        resizeRelocate(0, 0, button.getWidth(), button.getHeight());
    }

    void dispose() {
        children.removeListener(follow);
        children.forEach(this::release);
        children.remove(this);
    }

    private void carry(Node part) {
        if (part != this) {
            part.translateYProperty().bind(translateYProperty());
        }
    }

    /**
     * An icon can be used somewhere else afterward.
     */
    private void release(Node part) {
        if (part != this) {
            part.translateYProperty().unbind();
            part.setTranslateY(0);
        }
    }
}
