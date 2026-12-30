package dev.sui.sapphire;

import dev.sapphire.text.T;
import dev.sui.font.Fonts;
import dev.sui.font.SapphireFontRenderer;

/**
 * Draws text in Sapphire's menu font Geist.
 *
 * <p>Sizes are em sizes in GUI units. A label centers its capitals on a point, and other text starts at a pen whose
 * baseline is 0.75 em below it. A leading "§l" selects the bold font. Texts are written in English here and shown in
 * the game's language. The atlas is drawn at the GUI scale, so text lands on device pixels.
 */
public final class Type {
  private Type() {}

  private static boolean bold(String text) {
    return text != null && text.startsWith("§l");
  }

  private static String plain(String text) {
    return bold(text) ? text.substring(2) : text;
  }

  public static SapphireFontRenderer font(String text, float em) {
    // em sizes are cached per value, so they are rounded to quarter units
    float size = Math.max(4, Math.round(em * 4) / 4F);
    return bold(text) ? Fonts.bold(size) : Fonts.regular(size);
  }

  public static float width(String text, float em) {
    text = T.t(text);
    return font(text, em).getStringWidth(plain(text));
  }

  /**
   * Returns the text, or as much of its start as fits.
   *
   * <p>Minecraft's letters only come in whole sizes and cannot shrink slightly.
   */
  public static String cut(String text, float em, float room) {
    text = T.t(text);
    if (text == null || width(text, em) <= room) return text;
    int end = text.length();
    while (end > 1 && width(text.substring(0, end) + "...", em) > room) end--;
    return text.substring(0, end).trim() + "...";
  }

  /**
   * Draw text centered on {@code cx}, with its capitals centered on {@code cy}.
   */
  public static void label(String text, float cx, float cy, float em, int color) {
    if (text == null || text.isEmpty()) return;
    text = T.t(text);
    font(text, em).drawLabel(plain(text), cx, cy - em, 2 * em, color);
  }

  /**
   * Draw text whose visible shape is centered on (cx, cy), including descenders.
   *
   * <p>A word with descenders sits slightly higher than its capitals alone would.
   */
  public static void center(String text, float cx, float cy, float em, int color) {
    if (text == null || text.isEmpty()) return;
    text = T.t(text);
    boolean descends = plain(text).matches(".*[gjpqy,;].*");
    label(text, cx, cy - (descends ? 0.07F * em : 0), em, color);
  }

  /**
   * Draw text from {@code x} with its capitals centered on {@code cy}.
   */
  public static void left(String text, float x, float cy, float em, int color) {
    if (text == null || text.isEmpty()) return;
    text = T.t(text);
    font(text, em).drawInBox(plain(text), x, cy - em, 2 * em, color);
  }

  /**
   * Draw text with its pen at (x, y), where the baseline is 0.75 em below {@code y}.
   */
  public static void text(String text, float x, float y, float em, int color) {
    if (text == null || text.isEmpty()) return;
    text = T.t(text);
    SapphireFontRenderer font = font(text, em);
    font.drawString(plain(text), x, y + 0.4F * em - font.capMiddle(plain(text)) + 0.0F, color);
  }

  public static void shadow(String text, float x, float y, float em, int color) {
    if (text == null || text.isEmpty()) return;
    text = T.t(text);
    SapphireFontRenderer font = font(text, em);
    font.drawStringWithShadow(plain(text), x, y + 0.4F * em - font.capMiddle(plain(text)), color);
  }
}
