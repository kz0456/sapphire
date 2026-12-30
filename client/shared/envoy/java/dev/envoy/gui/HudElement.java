package dev.envoy.gui;

import dev.envoy.render.HudUnits;

/**
 * An element of the HUD layout editor.
 *
 * <p>Its coordinates are fractions of the screen, and positions on a screen are in HUD units instead of GUI units.
 */
public abstract class HudElement {
    public abstract String name();
    public abstract float getX();
    public abstract void setX(float value);
    public abstract float getY();
    public abstract void setY(float value);

    /**
     * Returns the point on this screen that a drag moves.
     */
    public abstract float[] handle(HudUnits units);

    /**
     * Returns the squares the element is drawn in on this screen, each as {@code {left, top, right, bottom}}.
     */
    public abstract float[][] bounds(HudUnits units);

    /**
     * Draw an example. The matrix is already in HUD units.
     */
    public abstract void renderPreview(HudUnits units);

    final boolean contains(float x, float y, HudUnits units) {
        for (float[] square : bounds(units)) {
            if (x >= square[0] && x < square[2] && y >= square[1] && y < square[3]) return true;
        }
        return false;
    }
}
