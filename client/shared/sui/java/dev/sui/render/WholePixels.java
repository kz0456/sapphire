package dev.sui.render;

import dev.sui.Sui;
import dev.sui.sapphire.Gfx;
import net.minecraft.client.Minecraft;
import net.minecraft.client.shader.Framebuffer;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/**
 * Draws Minecraft's font and icons at any size without uneven pixels.
 *
 * <p>The content is drawn into a picture where each of its pixels is a whole number of screen pixels, which is then scaled
 * down to the wanted size.
 */
public final class WholePixels {
  /**
   * The free room around the content in the picture, in its own pixels.
   */
  private static final int MARGIN = 2;

  /**
   * How far from a whole number a size still counts as one, as scales are stored in hundredths.
   */
  private static final float NEAR = .011F;

  private static Framebuffer picture;
  private static boolean broken;

  /**
   * How much larger the content is being drawn, or 0 while it is not.
   */
  private static float drawing;
  private static float pixelTop;
  private static int usedHeight;

  private WholePixels() {}

  /**
   * Returns how much larger content has to be drawn into the picture, or 1 when it can be drawn directly.
   *
   * @param pixels The screen pixels per pixel of the content.
   */
  public static float factor(float pixels) {
    if (broken || drawing != 0 || pixels <= .5F || Math.abs(pixels - Math.round(pixels)) < NEAR) return 1;
    return (float) Math.ceil(pixels) / pixels;
  }

  /**
   * Draws content at the size it has in the current matrix, which must be in GUI units.
   *
   * @param x The left edge of what is drawn, in GUI units.
   * @param originX A point that has to stay on a whole pixel, in GUI units.
   * @param factor From {@link #factor}.
   * @param content Draws the content in GUI units of the whole screen.
   */
  public static void draw(float x, float y, float w, float h, float originX, float originY, float factor, Runnable content) {
    Minecraft mc = Minecraft.getMinecraft();
    int gui = Gfx.guiScale();
    // everything below is in screen pixels from the top left, until it is multiplied by the factor
    float left = Math.round(originX * gui), top = Math.round(originY * gui);
    int before = (int) Math.ceil((left - x * gui) * factor) + MARGIN, above = (int) Math.ceil((top - y * gui) * factor) + MARGIN;
    int wide = before + (int) Math.ceil(((x + w) * gui - left) * factor) + MARGIN;
    int tall = above + (int) Math.ceil(((y + h) * gui - top) * factor) + MARGIN;
    if (wide <= 0 || tall <= 0) return;
    int most = Minecraft.getGLMaximumTextureSize();
    if (wide > most || tall > most) {
      content.run();
      return;
    }
    left -= before / factor;
    top -= above / factor;
    int target = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
    float drawnWide = wide / factor, drawnTall = tall / factor;
    try {
      prepare(wide, tall);
      GL11.glMatrixMode(GL11.GL_PROJECTION);
      GL11.glPushMatrix();
      GL11.glLoadIdentity();
      GL11.glOrtho(left / gui, (left + drawnWide) / gui, (top + drawnTall) / gui, top / gui, 1000, 3000);
      GL11.glMatrixMode(GL11.GL_MODELVIEW);
      GL11.glPushMatrix();
      GL11.glLoadIdentity();
      GL11.glTranslatef(0, 0, -2000);
      drawing = factor;
      pixelTop = top;
      usedHeight = tall;
      try {
        content.run();
      } finally {
        drawing = 0;
        GL11.glPopMatrix();
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glPopMatrix();
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
      }
    } catch (RuntimeException | LinkageError error) {
      broken = true;
      Sui.reportOnce("smooth HUD scaling (drawing directly instead)", error);
      return;
    } finally {
      GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, target);
      GL11.glViewport(0, 0, mc.displayWidth, mc.displayHeight);
    }
    picture.bindFramebufferTexture();
    float u = wide / (float) picture.framebufferTextureWidth, v = tall / (float) picture.framebufferTextureHeight;
    Gfx.picture(left / gui, top / gui, drawnWide / gui, drawnTall / gui, 0, v, u, 0);
    picture.unbindFramebufferTexture();
  }

  /**
   * Makes the picture large enough, clears it and draws into it from now on.
   */
  private static void prepare(int wide, int tall) {
    if (picture == null || picture.framebufferWidth < wide || picture.framebufferHeight < tall) {
      int w = picture == null ? 0 : picture.framebufferWidth, h = picture == null ? 0 : picture.framebufferHeight;
      if (picture != null) picture.deleteFramebuffer();
      picture = new Framebuffer(Math.max(w, wide + 63 & ~63), Math.max(h, tall + 63 & ~63), true);
      picture.setFramebufferFilter(GL11.GL_LINEAR);
    }
    picture.bindFramebuffer(false);
    GL11.glViewport(0, 0, wide, tall);
    GL11.glPushAttrib(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);
    GL11.glColorMask(true, true, true, true);
    GL11.glDepthMask(true);
    GL11.glClearColor(0, 0, 0, 0);
    GL11.glClearDepth(1);
    GL11.glClear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);
    GL11.glPopAttrib();
  }

  /**
   * Hides everything below a line, until the scissor test is disabled.
   *
   * @param bottom The line in screen pixels from the bottom.
   */
  public static void clipBelow(int bottom) {
    Minecraft mc = Minecraft.getMinecraft();
    GL11.glEnable(GL11.GL_SCISSOR_TEST);
    if (drawing == 0) {
      GL11.glScissor(0, bottom, mc.displayWidth, Math.max(0, mc.displayHeight - bottom));
      return;
    }
    int from = usedHeight - Math.round((mc.displayHeight - bottom - pixelTop) * drawing);
    GL11.glScissor(0, Math.max(0, from), picture.framebufferWidth, Math.max(0, usedHeight - Math.max(0, from)));
  }
}
