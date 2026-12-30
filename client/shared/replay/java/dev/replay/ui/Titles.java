package dev.replay.ui;

import dev.replay.api.Title;
import dev.replay.api.TitlePainter;
import dev.replay.ui.kit.Native;
import dev.sui.font.Fonts;
import dev.sui.font.SapphireFontRenderer;
import dev.sui.sapphire.Soft;
import net.minecraft.client.Minecraft;

/**
 * Paints titles into the picture.
 *
 * <p>The preview and the export share this, so they look the same.
 */
final class Titles implements TitlePainter {
  static final Titles PAINTER = new Titles();

  /**
   * The fonts drawn at 24, 48, 96 and 192 pixels.
   *
   * <p>The nearest larger one is scaled down, which stays sharp.
   */
  private static final SapphireFontRenderer[] FACES = new SapphireFontRenderer[4];
  private static final float STEP = 1.22F, PAD_X = 0.42F, PAD_Y = 0.26F;

  /**
   * The box of a title and the size of its letters, in pixels of the picture.
   */
  static final class Box {
    float x, y, w, h, em;
    String[] lines;
  }

  private Titles() {}

  private static SapphireFontRenderer face(int i) {
    if (FACES[i] == null) FACES[i] = Fonts.hudFace(4 << i, true);
    return FACES[i];
  }

  /**
   * Whether the text has letters the menu font lacks, which are drawn with the game's font.
   */
  private static boolean foreign(String text) {
    for (int i = 0; i < text.length(); i++) if (text.charAt(i) > 255) return !face(2).drawable(text);
    return false;
  }

  private static float width(String line, float em) {
    if (foreign(line)) return Minecraft.getMinecraft().fontRendererObj.getStringWidth(line) * em / 9;
    return face(2).getStringWidth(line) * em / 16;
  }

  /**
   * Returns the box of a title, or null if it is blank.
   *
   * <p>The box is kept inside the picture.
   */
  static Box box(Title title, int width, int height) {
    if (title.text.trim().isEmpty()) return null;
    Box box = new Box();
    box.lines = title.text.split("\n", -1);
    box.em = title.size * height;
    float text = 0;
    for (String line : box.lines) text = Math.max(text, width(line, box.em));
    float all = text + 2 * PAD_X * box.em;
    if (all > width * 0.9F) {
      box.em *= width * 0.9F / all;
      text *= width * 0.9F / all;
    }
    box.w = text + 2 * PAD_X * box.em;
    box.h = (1 + (box.lines.length - 1) * STEP + 2 * PAD_Y) * box.em;
    box.x = Math.max(0, Math.min(width - box.w, title.x * width - box.w / 2));
    box.y = Math.max(0, Math.min(height - box.h, title.y * height - box.h / 2));
    return box;
  }

  @Override
  public void paint(Title title, int width, int height, float opacity) {
    if (opacity <= 0.004F) return;
    Box box = box(title, width, height);
    if (box == null) return;
    if (title.back != Title.Back.NONE)
      Soft.rounded(box.x, box.y, box.w, box.h, title.back == Title.Back.ROUNDED ? box.em * 0.34F : 0, Math.round(0x99 * opacity) << 24, 1);
    int alpha = Math.round((title.argb >>> 24) * opacity);
    if (alpha < 4) return;
    float offset = Math.max(1, box.em * 0.045F);
    for (int i = 0; i < box.lines.length; i++) {
      float cy = box.y + (PAD_Y + 0.5F + i * STEP) * box.em, left = box.x + (box.w - width(box.lines[i], box.em)) / 2;
      if (title.back == Title.Back.NONE) line(box.lines[i], left + offset, cy + offset, box.em, Math.round(alpha * 0.55F) << 24);
      line(box.lines[i], left, cy, box.em, alpha << 24 | title.argb & 0xFFFFFF);
    }
  }

  private static void line(String text, float x, float cy, float em, int color) {
    if (text.isEmpty() || color >>> 24 < 4) return;
    if (foreign(text)) {
      Native.place(x, cy - em * 3.5F / 9, em / 9);
      Minecraft.getMinecraft().fontRendererObj.drawString(text, 0, 0, color);
    } else {
      int i = 0;
      while (i < 3 && (24 << i) < em) i++;
      SapphireFontRenderer face = face(i);
      float scale = em / (4 << i);
      Native.place(x, cy - face.capMiddle(text) * scale, scale);
      face.drawString(text, 0, 0, color);
    }
    Native.back();
  }
}
