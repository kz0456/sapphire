package dev.sui.input;

/**
 * A key that keeps something on while it is held and, if latching is allowed, leaves it on after a quick tap.
 *
 * <p>Used for the "Press to switch" option of Zoom. A press starts it and releasing ends it, unless the release ends the
 * tap that started it. It then stays on until the next press is released, no matter how long that one is held. Uses no
 * game classes.
 */
public final class KeyLatch {
  /**
   * A press released within this many milliseconds is a tap.
   */
  public static final long TAP_MILLIS = 200L;

  private boolean on, endOnRelease, wasDown;
  private long pressedAt;

  /**
   * Read the state of the key, which is done once per tick.
   *
   * @param presses The presses since the last reading. Two of them mean a release in between.
   * @param down Whether the key is currently down.
   * @param latch Whether a tap may leave it on.
   */
  public void sample(long now, int presses, boolean down, boolean latch) {
    for (int i = 0; i < presses; i++) {
      if (i > 0 || wasDown) release(now, latch);
      press(now);
    }
    // the key is down without a counted press. the game returned a key held through a screen to its binding, so it
    // counts as held
    if (presses == 0 && down && !wasDown) press(now);
    if (!down && (presses > 0 || wasDown)) release(now, latch);
    wasDown = down;
  }

  private void press(long now) {
    if (on) {
      endOnRelease = true;
    } else {
      on = true;
      endOnRelease = false;
      pressedAt = now;
    }
  }

  private void release(long now, boolean latch) {
    if (!on) return;
    if (latch && !endOnRelease && now - pressedAt <= TAP_MILLIS) return;
    end();
  }

  /**
   * End it now, because a screen opened, the world was left or the module was switched off.
   */
  public void end() {
    on = false;
    endOnRelease = false;
  }

  public boolean on() {
    return on;
  }
}
