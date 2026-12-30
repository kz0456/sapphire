package dev.sui.input;

/**
 * A key that switches something with a tap and still works as a normal held key. Used by Toggle sprint and Toggle
 * sneak.
 *
 * <p>A tap is a press released within {@code tapMillis}. A longer press is the key held the usual way, and the toggle is
 * off once it is released. Presses while a screen is open belong to that screen and change nothing. The same goes for
 * anything while taps may not switch, such as when flying. The physical key can be read as often as the caller likes,
 * as only changes matter. Uses no game classes, so plain Java checks can run it.
 */
public final class TapToggle {
  private static final long NEVER = Long.MIN_VALUE;

  private final long tapMillis;
  private boolean toggled, wasDown;
  private long pressedAt = NEVER;

  public TapToggle(long tapMillis) {
    this.tapMillis = tapMillis;
  }

  /**
   * Read the state of the key.
   *
   * @param down Whether the physical key is down.
   * @param inWorld Whether no screen is open.
   * @param mayToggle Whether a release now may change the toggle, which is not the case while flying.
   */
  public void sample(long now, boolean down, boolean inWorld, boolean mayToggle) {
    if (!inWorld) {
      // forget a press in progress, as releasing the key after the screen closes is not a tap
      pressedAt = NEVER;
    } else if (down && !wasDown) {
      pressedAt = now;
    } else if (!down && wasDown) {
      // a tap flips the toggle. any other release in the world leaves both the key and the toggle off
      if (mayToggle) toggled = !toggled && pressedAt != NEVER && now - pressedAt <= tapMillis;
      pressedAt = NEVER;
    }
    wasDown = down;
  }

  public boolean toggled() {
    return toggled;
  }

  /**
   * Switch the toggle off and forget a press in progress.
   *
   * <p>Used when the option or module is switched off.
   */
  public void clear() {
    toggled = false;
    pressedAt = NEVER;
  }
}
