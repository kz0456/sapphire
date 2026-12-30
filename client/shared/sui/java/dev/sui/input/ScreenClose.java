package dev.sui.input;

/**
 * Knows what closed a screen, which is a key, a left click or something else such as the server.
 */
public final class ScreenClose {
  public static final int OTHER = 0, KEY = 1, CLICK = 2;
  private static int reading, closedBy = -1;

  private ScreenClose() {}

  /**
   * Set what the screen is about to handle, or {@link #OTHER} once its input was read.
   */
  public static void reading(int what) { reading = what; }

  /**
   * Invoked when a screen closes and the game continues.
   */
  public static void closed() { closedBy = reading; }

  /**
   * Returns what closed the last screen, or -1 if none closed since the last call.
   */
  public static int take() {
    int was = closedBy;
    closedBy = -1;
    return was;
  }
}
