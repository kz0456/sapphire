package dev.sui.chat;

import dev.sui.hud.LayoutMath;

/**
 * Calculates the size of the chat for the Chat card, on top of Minecraft's own chat scale.
 *
 * <p>Everything grows together, so a message wraps where it did before. A scale of 1 leaves everything as in vanilla.
 */
public final class ChatScale {
  /**
   * The height of a line, the room below the chat and the space kept free at the screen's other edges, in GUI units.
   */
  private static final int LINE = 9, UNDER = 28, FREE = 4;

  /**
   * Returns the final scale, rounded to whole screen pixels per text pixel as uneven ones look rough.
   */
  public static float scale(float vanilla, float chosen, int guiScale) {
    return chosen == 1 || vanilla <= 0 ? vanilla : LayoutMath.crisp(vanilla * chosen, Math.max(1, guiScale));
  }

  /**
   * Returns the width of the box at this scale, limited to the edge of the screen.
   */
  public static int width(int width, float vanilla, float scale, int screenWidth) {
    if (scale == vanilla || vanilla <= 0) return width;
    // the box is 4 text pixels wider than its lines and starts at 2.
    int most = (int) (screenWidth - 2 - 4 * scale - FREE);
    return Math.max(40, Math.min(most, (int) Math.ceil(width * (scale / vanilla) - 0.001F)));
  }

  /**
   * Returns how many lines to show. This is as many as before, limited to the top of the screen.
   */
  public static int lines(int lines, float vanilla, float scale, int screenHeight) {
    if (scale == vanilla) return lines;
    return Math.max(1, Math.min(lines, (int) ((screenHeight - UNDER - FREE) / (LINE * scale))));
  }

  private ChatScale() {}
}
