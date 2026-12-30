package dev.sui.hud;

/**
 * The units of the HUD.
 *
 * <p>A HUD unit is 2 device pixels at any GUI scale, so a box keeps its size when the GUI scale changes, and 4 device
 * pixels above GUI scale 4 for very large windows. Menus stay on the GUI scale. The HUD scale setting chooses between
 * {@link #AUTO}, {@link #FIXED} (always 2) and {@link #GUI_SCALE} (a unit is a GUI unit).
 */
public final class HudSpace {
  public static final int AUTO = 0, FIXED = 1, GUI_SCALE = 2;

  public final int displayWidth, displayHeight, guiScale, mode;

  /**
   * The device pixels per HUD unit.
   */
  public final int density;

  /**
   * The GUI units per HUD unit.
   */
  public final float ratio;

  /**
   * The size of the screen in HUD units.
   *
   * <p>Half a unit is left over in a window with an odd size.
   */
  public final double width, height;

  public HudSpace(int displayWidth, int displayHeight, int guiScale, int mode) {
    this.displayWidth = displayWidth;
    this.displayHeight = displayHeight;
    this.guiScale = Math.max(1, guiScale);
    this.mode = mode;
    if (mode == GUI_SCALE) ratio = 1.0f;
    else {
      float pixels = 2.0f;
      if (mode == AUTO && (float) this.guiScale > 4.0f) pixels *= 2.0f;
      ratio = pixels / (float) this.guiScale;
    }
    density = Math.max(1, (int) ((float) this.guiScale * ratio));
    width = (double) displayWidth / (double) density;
    height = (double) displayHeight / (double) density;
  }

  public boolean same(int displayWidth, int displayHeight, int guiScale, int mode) {
    return this.displayWidth == displayWidth && this.displayHeight == displayHeight && this.guiScale == Math.max(1, guiScale) && this.mode == mode;
  }

  /**
   * Returns the width a box anchors to.
   *
   * <p>A box that follows the GUI scale uses the game's own screen width in whole GUI units, rounded up, so it sits where
   * the game would put it.
   */
  public double areaWidth(boolean guiScaled) {
    return guiScaled ? (double) (int) Math.ceil(width * (double) ratio - 0.01) / (double) ratio : width;
  }

  public double areaHeight(boolean guiScaled) {
    return guiScaled ? (double) (int) Math.ceil(height * (double) ratio - 0.01) / (double) ratio : height;
  }

  /**
   * Returns the width the editor keeps dragged boxes inside.
   */
  public float editorWidth() {
    if (mode == GUI_SCALE) return (float) (int) Math.ceil((double) displayWidth / (double) guiScale);
    return (float) ((double) displayWidth / (double) guiScale / (double) ratio);
  }

  public float editorHeight() {
    if (mode == GUI_SCALE) return (float) (int) Math.ceil((double) displayHeight / (double) guiScale);
    return (float) ((double) displayHeight / (double) guiScale / (double) ratio);
  }

  /**
   * Returns a coordinate in device pixels converted to HUD units.
   */
  public float units(float pixels) {
    return (float) ((double) pixels / (double) density);
  }
}
