package dev.sui.gui;

import dev.sui.render.Draw;
import net.minecraft.util.ResourceLocation;

/**
 * The colors (RGB) and motion timings of the menu.
 */
public final class SapphireTheme {
  static final int INK = 0x08090C, PANEL = 0x0B0C10, RAISED = 0x14161B;
  static final int TEXT = 0xF2F4F8, MUTED = 0xA8AEBB, DIM = 0x727987;
  static final int ACCENT = 0x4F8DFF, ACCENT_SOFT = 0x8DB8FF, DANGER = 0xF2848F;
  public static final int HOVER_MS = 160, REVEAL_MS = 260;
  static final ResourceLocation LOGO = new ResourceLocation("sapphire", "ui/logo.png");

  static int alpha(int rgb, float opacity) {
    return Math.round(255 * opacity) << 24 | rgb;
  }

  public static void plate(float x, float y, float w, float h, float hot, boolean primary) {
    float radius = Math.min(5, h * .3f);
    int edge = Draw.lerpColor(primary ? 0x3EFFFFFF : 0x2AFFFFFF, 0xD94F8DFF, hot);
    int fill = Draw.lerpColor(0xDA08090C, 0xEF1B2D49, hot);
    Draw.rounded(x, y, x + w, y + h, radius, edge);
    Draw.rounded(x + .7f, y + .7f, x + w - .7f, y + h - .7f, radius - .7f, fill);
  }

  private SapphireTheme() {}

  /**
   * An exponential ease-out, which arrives fast and settles slowly without overshooting.
   */
  static float out(float progress) {
    if (progress <= 0) return 0;
    if (progress >= 1) return 1;
    return 1 - (float)Math.pow(2, -10 * progress);
  }
}
