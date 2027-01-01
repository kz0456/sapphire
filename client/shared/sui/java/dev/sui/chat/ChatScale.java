package dev.sui.chat;

/**
 * Calculates the size of the chat for the Chat card, on top of Minecraft's own chat options.
 *
 * <p>Everything grows together, so a message wraps where it did before. A scale of 1 leaves everything as in vanilla.
 */
public final class ChatScale {
  /**
   * The height of a line, the room below the chat and the space kept free at the screen's other edges, in GUI units.
   */
  public static final int LINE = 9, UNDER = 28, FREE = 4;

  /**
   * The left edge of the chat, and how much wider than its lines it is in text pixels.
   */
  public static final int LEFT = 2, WIDER = 4;

  /**
   * The room that the text field of an open chat takes at the bottom of the screen.
   */
  public static final int TYPING = 16;

  /**
   * Returns the width that the game gives the chat for its width option.
   */
  public static int vanillaWidth(float option) {
    return (int) Math.floor(option * 280 + 40);
  }

  /**
   * Returns how many lines the game shows for one of its chat height options.
   */
  public static int vanillaLines(float option) {
    return (int) Math.floor(option * 160 + 20) / LINE;
  }

  /**
   * Returns the width of the box at this scale, limited to the edge of the screen.
   */
  public static int width(int width, float vanilla, float scale, int screenWidth) {
    return (int) Math.ceil(exactWidth(width, vanilla, scale, screenWidth) - 0.001F);
  }

  /**
   * Returns the width before it is rounded up to whole GUI units, which grows evenly with the scale.
   */
  public static float exactWidth(int width, float vanilla, float scale, int screenWidth) {
    if (scale == vanilla || vanilla <= 0) return width;
    int most = (int) (screenWidth - LEFT - WIDER * scale - FREE);
    return Math.max(40, Math.min(most, width * (scale / vanilla)));
  }

  /**
   * Returns how many lines to show. This is as many as before, limited to the top of the screen.
   *
   * @param bottom The bottom edge of the chat.
   */
  public static int lines(int lines, float scale, float bottom) {
    return Math.max(1, Math.min(lines, (int) ((bottom - FREE) / (LINE * scale) + 0.001F)));
  }

  private ChatScale() {}
}
