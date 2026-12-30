package dev.replay.ui.kit;

/**
 * An area of the canvas that reacts to the mouse.
 *
 * <p>Created again every frame and kept by its ID.
 */
public final class Zone {
  public interface Drag {
    /**
     * Invoked from the press on with the pointer in canvas units.
     *
     * @param done Whether the button was released.
     */
    void at(float x, float y, boolean done);
  }

  public interface Turn {
    void by(float notches);
  }

  public final Object id;
  float x, y, w, h;
  long frame;
  Runnable press, click, doubleClick, right, middle;
  Drag drag;
  Turn wheel;
  String tip = "", keys = "";
  boolean disabled;

  Zone(Object id) {
    this.id = id;
  }

  void clear() {
    press = click = doubleClick = right = middle = null;
    drag = null;
    wheel = null;
    tip = keys = "";
    disabled = false;
  }

  /**
   * Set the action for when the button is pressed.
   */
  public Zone press(Runnable action) {
    press = action;
    return this;
  }

  /**
   * Set the action for when the button is released inside, as buttons do.
   */
  public Zone click(Runnable action) {
    click = action;
    return this;
  }

  public Zone doubleClick(Runnable action) {
    doubleClick = action;
    return this;
  }

  public Zone right(Runnable action) {
    right = action;
    return this;
  }

  public Zone drag(Drag action) {
    drag = action;
    return this;
  }

  public Zone wheel(Turn action) {
    wheel = action;
    return this;
  }

  public Zone tip(String text) {
    tip = text == null ? "" : text;
    return this;
  }

  public Zone tip(String text, String shortcut) {
    keys = shortcut == null ? "" : shortcut;
    return tip(text);
  }

  public Zone enabled(boolean on) {
    disabled = !on;
    return this;
  }

  boolean has(float px, float py) {
    return px >= x && py >= y && px < x + w && py < y + h;
  }
}
