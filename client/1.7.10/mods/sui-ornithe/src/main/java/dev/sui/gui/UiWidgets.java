package dev.sui.gui;

import dev.sui.font.Fonts;
import dev.sui.render.Draw;
import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.GL11;

public final class UiWidgets {
  public static final int RED = (0xFF000000 | SapphireTheme.ACCENT),
      GREEN = 0xFF3665A8,
      PANEL = 0xF2000000 | SapphireTheme.PANEL,
      FIELD = 0xFF000000 | SapphireTheme.RAISED,
      MUTED = 0xFF000000 | SapphireTheme.MUTED;

  public static void button(
      String label, float x, float y, float w, float h, boolean hover, boolean active) {
    Draw.rounded(x, y, x + w, y + h, 3, active ? RED : hover ? GREEN : FIELD);
    Fonts.regular().drawLabel(label, x + w / 2, y, h, 0xFFFFFFFF);
  }

  public static void toggle(float x, float y, boolean on, boolean hover) {
    Draw.rounded(x, y, x + 28, y + 14, 7, on ? RED : hover ? 0xFF596170 : 0xFF444B57);
    Draw.rounded(on ? x + 15 : x + 2, y + 2, on ? x + 26 : x + 13, y + 12, 5, 0xFFFFFFFF);
  }

  /**
   * Draws a 1 px outline around (x, y) - (x2, y2).
   */
  public static void outline(float x, float y, float x2, float y2, int color) {
    Draw.rect(x, y, x2, y + 1, color);
    Draw.rect(x, y2 - 1, x2, y2, color);
    Draw.rect(x, y + 1, x + 1, y2 - 1, color);
    Draw.rect(x2 - 1, y + 1, x2, y2 - 1, color);
  }

  /**
   * Draws a panel with a tinted, see-through fill and a faint hairline that follows its rounded corners.
   */
  public static void glass(float x, float y, float x2, float y2, float radius, int fill) {
    Draw.rounded(x, y, x2, y2, radius, fill);
    Draw.roundedOutline(x, y, x2, y2, radius, hairline(), 0x2AFFFFFF);
  }

  /**
   * Returns the thickness of outlines: one framebuffer pixel at GUI scales 1 and 2, and half a GUI unit above that.
   */
  public static float hairline() {
    int scale = dev.sapphire.compat.Compat.scaled(Minecraft.getMinecraft()).getScaleFactor();
    return Math.max(.5f, 1f / Math.max(1, scale));
  }

  /**
   * Draws an outlined glass button that lightens on hover.
   *
   * @param active Whether to use the selection color.
   */
  public static void glassButton(String label, float x, float y, float w, float h, boolean hover, boolean active, boolean bold) {
    SapphireTheme.plate(x, y, w, h, hover ? 1 : active ? .7f : 0, active);
    if (label == null || label.isEmpty()) return;
    int text = hover || active ? 0xFFFFFFFF : 0xE6F2F2F2;
    if (bold) Fonts.bold().drawLabel(label, x + w / 2, y, h, text);
    else if (Fonts.regular().getStringWidth(label) > w - 6)
      // a label that would touch the edges uses the 8 pt face
      Fonts.regular(8f).drawLabel(label, x + w / 2, y, h, text);
    else Fonts.regular().drawLabel(label, x + w / 2, y, h, text);
  }

  public static void cbButton(
      String label, float x, float y, float w, float h, boolean hover, boolean active) {
    glassButton(label, x, y, w, h, hover, active, true);
  }

  public static void stateButton(
      String label, float x, float y, float w, float h, boolean on, boolean hover) {
    glassButton(label, x, y, w, h, hover, false, false);
  }

  public static void pill(
      String label, float x, float y, float w, float h, boolean active, boolean hover) {
    Draw.rounded(x, y, x + w, y + h, h / 2, active ? 0xB3365F9A : hover ? 0x33FFFFFF : 0x1AFFFFFF);
    Fonts.regular().drawLabel(label, x + w / 2, y, h, active || hover ? 0xFFFFFFFF : MUTED);
  }

  public static void toggleSwitch(float x, float y, float w, float h, boolean on, boolean hover) {
    Draw.rounded(x, y, x + w, y + h, h / 2, on ? RED : hover ? 0xFF596170 : 0xFF252930);
    float d = Math.max(6, h - 6);
    float kx = on ? x + w - d - 3 : x + 3;
    Draw.rounded(kx, y + 3, kx + d, y + 3 + d, d / 2, 0xFFFFFFFF);
    String label = on ? "On" : "Off";
    float zone = w - d - 6;
    float zx = on ? x + 3 : x + d + 3;
    Fonts.regular().drawLabel(label, zx + zone / 2, y, h, on ? 0xFFFFFFFF : MUTED);
  }

  public static void slider(float x, float y, float w, float progress, boolean hover) {
    progress = Math.max(0, Math.min(1, progress));
    Draw.rounded(x, y, x + w, y + 2, 1, hover ? 0xFF687180 : 0xFF252930);
    Draw.rounded(x, y, x + w * progress, y + 2, 1, RED);
    Draw.rounded(x + w * progress - 3, y - 2, x + w * progress + 3, y + 4, 3, 0xFF8DB8FF);
    Draw.rounded(
        x + w * progress - 1.5f, y - .5f, x + w * progress + 1.5f, y + 2.5f, 1.5f, 0xFFFFFFFF);
  }

  public static void choice(String value, float x, float y, float w, float h, boolean hover) {
    Draw.rounded(x, y, x + w, y + h, 2, hover ? 0xFF20242B : FIELD);
    Fonts.bold().drawInBox("<", x + 5, y, h, MUTED);
    Fonts.regular().drawLabel(value, x + w / 2, y, h, 0xFFFFFFFF);
    Fonts.bold().drawInBox(">", x + w - 10, y, h, MUTED);
  }

  public static void field(String value, float x, float y, float w, float h, boolean focused) {
    Draw.rounded(x, y, x + w, y + h, 2, focused ? 0xFF20242B : FIELD);
    if (focused) {
      Draw.rect(x, y, x + w, y + 1, RED);
      Draw.rect(x, y + h - 1, x + w, y + h, RED);
    }
    Fonts.regular().drawInBox(value, x + 4, y, h, 0xFFFFFFFF);
  }

  /**
   * The zoom of the menu, in framebuffer pixels per menu pixel.
   *
   * <p>Set by the open menu screen.
   */
  public static float zoom = 1f;

  public static void beginClip(int x, int y, int w, int h) {
    int scale =
        dev.sapphire.compat.Compat.scaled(Minecraft.getMinecraft()).getScaleFactor();
    GL11.glEnable(GL11.GL_SCISSOR_TEST);
    GL11.glScissor(
        x * scale,
        Minecraft.getMinecraft().displayHeight - (y + h) * scale,
        Math.max(0, w * scale),
        Math.max(0, h * scale));
  }

  /**
   * Begins a clip given in menu pixels.
   */
  public static void beginClipPx(int x, int y, int w, int h) {
    GL11.glEnable(GL11.GL_SCISSOR_TEST);
    // menu coordinates are zoomed pixels, so convert to framebuffer pixels
    int zx = Math.round(x * zoom), zy = Math.round(y * zoom), zw = Math.round(w * zoom), zh = Math.round(h * zoom);
    GL11.glScissor(zx, Minecraft.getMinecraft().displayHeight - (zy + zh), Math.max(0, zw), Math.max(0, zh));
  }

  /**
   * Begins a clip given in framebuffer pixels from the top left, whatever the menu's zoom is.
   */
  public static void clipDevice(int x, int y, int w, int h) {
    GL11.glEnable(GL11.GL_SCISSOR_TEST);
    GL11.glScissor(x, Minecraft.getMinecraft().displayHeight - (y + h), Math.max(0, w), Math.max(0, h));
  }

  public static void endClip() {
    GL11.glDisable(GL11.GL_SCISSOR_TEST);
  }

  private UiWidgets() {}
}
