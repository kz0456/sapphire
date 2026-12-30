package dev.replay.ui.kit;

/**
 * A small panel over the page, such as a menu, list or palette.
 *
 * <p>A click beside it or Escape closes it.
 */
public abstract class Popup {
  long openedAt, closedAt;

  /**
   * The point the popup belongs to. It opens below, or above if there is no room.
   */
  float x, y, above;
  boolean rightAligned;

  protected abstract float width(Ui ui);
  protected abstract float height(Ui ui);
  protected abstract void draw(Ui ui, float x, float y);

  /**
   * Handle a key before a focused text field does.
   *
   * @return Whether it was used.
   */
  protected boolean before(Ui ui, int key) {
    return false;
  }

  /**
   * Handle a key.
   *
   * @return Whether it was used.
   */
  protected boolean key(Ui ui, char typed, int key) {
    return false;
  }

  /**
   * Open at a point, such as the pointer.
   */
  public Popup at(float x, float y) {
    this.x = x;
    this.y = above = y;
    return this;
  }

  /**
   * Open under a control.
   */
  public Popup under(float left, float top, float bottom) {
    x = left;
    y = bottom + 3;
    above = top - 3;
    return this;
  }

  public Popup underRight(float right, float top, float bottom) {
    rightAligned = true;
    return under(right, top, bottom);
  }
}
