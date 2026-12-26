package io.github.justedlev.spawnkeeper.ui;

import javafx.scene.control.Button;
import javafx.scene.control.skin.ButtonSkin;

/**
 * A button with a movable {@link ButtonFace}. {@code style.css} sets it, also for the standard buttons of dialogs.
 */
public final class RaisedButtonSkin extends ButtonSkin {

    /**
     * Null while the constructor of the superclass runs.
     */
    private final ButtonFace face;

    public RaisedButtonSkin(Button button) {
        super(button);
        face = new ButtonFace(getChildren());
    }

    @Override
    protected void updateChildren() {
        super.updateChildren();
        if (face != null) {
            face.addBehindContent();
        }
    }

    @Override
    protected void layoutChildren(double x, double y, double width, double height) {
        super.layoutChildren(x, y, width, height);
        face.cover(getSkinnable());
    }

    @Override
    public void dispose() {
        if (getSkinnable() != null) {
            face.dispose();
        }
        super.dispose();
    }
}
