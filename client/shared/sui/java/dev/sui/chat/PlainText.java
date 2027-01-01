package dev.sui.chat;

import java.util.regex.Pattern;

/**
 * Turns a chat message into text that reads well outside the game.
 */
public final class PlainText {
  /**
   * A formatting character and what follows it, which the game never draws.
   */
  private static final Pattern CODE = Pattern.compile("\u00a7[^\n]?");
  private static final Pattern SPACES = Pattern.compile("[ \t]{2,}"), MARGINS = Pattern.compile(" ?\n ?");

  private PlainText() {}

  /**
   * Returns the text without color codes or the spaces servers use to center a line.
   */
  public static String of(String message) {
    return tidy(CODE.matcher(message).replaceAll(""));
  }

  /**
   * Returns the text with its color codes.
   */
  public static String coded(String message) {
    // the game ends every part with a reset, also the last one
    return tidy(message.replaceAll("(\u00a7r)+(?=\u00a7r|$)", ""));
  }

  private static String tidy(String text) {
    return MARGINS.matcher(SPACES.matcher(text.replace("\r", "")).replaceAll(" ")).replaceAll("\n").trim();
  }
}
