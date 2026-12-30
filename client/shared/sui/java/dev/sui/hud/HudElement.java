package dev.sui.hud;

import java.util.List;

/**
 * A draggable box in the HUD editor, which is a module placed by its anchor and offset.
 *
 * <p>The coordinates of the box are GUI units from the top left and already include its scale. The pointer is given in
 * device pixels.
 */
public interface HudElement {
  String name();

  boolean enabled();

  void enabled(boolean on);

  float x();

  float y();

  float width();

  float height();

  float scale();

  void scale(float value);

  /**
   * Move to the next size the box is drawn at, for one step of the wheel.
   */
  void stepScale(boolean up);

  /**
   * Returns the scale the content of the box is actually drawn at.
   */
  float drawScale();

  boolean locked();

  /**
   * Start a drag at this position of the pointer.
   */
  void dragStart(float pixelX, float pixelY);

  /**
   * Move the box with the pointer during a drag.
   *
   * <p>The box stays inside the screen.
   * @param snap Whether it lines up with the center of the screen and the other boxes of {@code all}.
   */
  void dragTo(float pixelX, float pixelY, boolean snap, List<HudElement> all);

  /**
   * End a drag or a resize with the wheel.
   *
   * <p>The box takes the anchor of the region of the screen it is in.
   */
  void dragEnd();

  /**
   * Move the box by a step in HUD units.
   *
   * @return False if it is against the edge of the screen.
   */
  boolean nudge(float dx, float dy);

  LayoutMath.Grips grips();

  int activeGrip();

  /**
   * Grab a scale handle at this position of the pointer.
   *
   * @return Whether there is one.
   */
  boolean handleGrab(float pixelX, float pixelY);

  /**
   * Scale the box from the corner opposite to the grabbed handle.
   */
  void handlePull(float pixelX, float pixelY);

  void handleRelease();

  /**
   * Restore the default placement, if there is one.
   */
  void resetLayout();

  /**
   * Returns the module drawn in this box.
   */
  AbstractHudModule module();

  /**
   * Whether the box is visible on the HUD.
   *
   * <p>The module stays on while it is hidden.
   */
  default boolean hudVisible() { return true; }

  default void hudVisible(boolean visible) { }

}
