package io.github.justedlev.spawnkeeper.ui;

import javafx.scene.control.ToggleButton;
import javafx.scene.control.skin.ToggleButtonSkin;

/**
 * The same as {@link RaisedButtonSkin} for a button that stays pressed while it is selected.
 */
public final class RaisedToggleButtonSkin extends ToggleButtonSkin {

    /**
     * Null while the constructor of the superclass runs.
     */
    private final ButtonFace face;

    public RaisedToggleButtonSkin(ToggleButton button) {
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
