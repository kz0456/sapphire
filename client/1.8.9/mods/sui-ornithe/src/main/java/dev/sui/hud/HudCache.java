package dev.sui.hud;

import dev.sapphire.replay.ReplayState;
import dev.sui.config.GlobalOptions;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.shader.Framebuffer;
import org.lwjgl.opengl.GL11;

/**
 * Draws the HUD into an offscreen picture a fixed number of times per second, and that picture in every frame.
 *
 * <p>The boxes (text, item icons, rounded backgrounds) can take a tenth of a frame at high frame rates, while one texture
 * is almost free.
 */
public final class HudCache {
  private static Framebuffer fbo;
  private static int width, height;
  private static long lastPaint;
  private static boolean broken;

  /**
   * The size of a tile.
   *
   * <p>Only the tiles that a box touched are drawn, as blending the whole screen can cost more than the HUD.
   */
  private static final int TILE = 64;
  private static final float MARGIN = 4f;
  private static boolean[] tiles;
  private static int cols, rows;

  /**
   * Whether the next frame has to repaint, as something changed how the HUD looks.
   */
  public static volatile boolean dirty = true;

  private HudCache() {}

  /**
   * Whether the HUD should go through the cache this frame.
   */
  public static boolean active() {
    int hz = GlobalOptions.hudRefresh;
    return !broken && !ReplayState.exporting && hz > 0 && hz < 250;
  }

  /**
   * Paints the HUD with {@code paint} when it is due, then draws the cached picture.
   *
   * <p>Must be called where the HUD is normally drawn.
   */
  static void draw(ScaledResolution resolution, java.util.function.Consumer<ScaledResolution> paint) {
    Minecraft mc = Minecraft.getMinecraft();
    int w = mc.displayWidth, h = mc.displayHeight;
    if (w <= 0 || h <= 0) return;
    try {
      if (fbo == null || w != width || h != height) {
        if (fbo != null) fbo.deleteFramebuffer();
        fbo = new Framebuffer(w, h, true);
        fbo.setFramebufferColor(0f, 0f, 0f, 0f);
        fbo.setFramebufferFilter(GL11.GL_NEAREST);
        width = w;
        height = h;
        cols = (w + TILE - 1) / TILE;
        rows = (h + TILE - 1) / TILE;
        tiles = new boolean[cols * rows];
        dirty = true;
      }
      long now = ReplayState.nanos();
      long interval = 1_000_000_000L / Math.max(1, GlobalOptions.hudRefresh);
      if (dirty || now - lastPaint >= interval) {
        dirty = false;
        lastPaint = now;
        java.util.Arrays.fill(tiles, false);
        fbo.framebufferClear();
        fbo.bindFramebuffer(true);
        try {
          paint.accept(resolution);
        } finally {
          mc.getFramebuffer().bindFramebuffer(true);
        }
      }
      paste(resolution);
    } catch (Throwable error) {
      // draw the HUD directly from now on
      broken = true;
      dev.sui.Sui.reportOnce("HUD cache (drawing directly instead)", error);
      try { mc.getFramebuffer().bindFramebuffer(true); } catch (Throwable ignored) { }
      paint.accept(resolution);
    }
  }

  /**
   * Marks the tiles under a painted box, given in GUI coordinates.
   */
  static void mark(float[] box, ScaledResolution r) {
    if (tiles == null) return;
    int[] t = LayoutMath.tiles(box, MARGIN, width / (float) r.getScaledWidth_double(), TILE, cols, rows);
    for (int y = t[1]; y <= t[3]; y++)
      for (int x = t[0]; x <= t[2]; x++) tiles[y * cols + x] = true;
  }

  /**
   * Draws the cached picture where boxes are.
   *
   * <p>Its colors are already multiplied by its alpha.
   */
  private static void paste(ScaledResolution r) {
    double sw = r.getScaledWidth_double(), sh = r.getScaledHeight_double();
    GlStateManager.enableTexture2D();
    GlStateManager.enableBlend();
    GlStateManager.tryBlendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
    GlStateManager.disableAlpha();
    GlStateManager.disableDepth();
    GlStateManager.color(1f, 1f, 1f, 1f);
    fbo.bindFramebufferTexture();
    Tessellator tess = Tessellator.getInstance();
    WorldRenderer wr = tess.getWorldRenderer();
    wr.begin(7, DefaultVertexFormats.POSITION_TEX);
    for (int row = 0; row < rows; row++) {
      for (int col = 0; col < cols; col++) {
        if (!tiles[row * cols + col]) continue;
        int start = col;
        while (col + 1 < cols && tiles[row * cols + col + 1]) col++;
        // runs never overlap, so nothing is blended twice
        double u0 = Math.min(1.0, start * TILE / (double) width), u1 = Math.min(1.0, (col + 1) * TILE / (double) width);
        double v0 = Math.min(1.0, row * TILE / (double) height), v1 = Math.min(1.0, (row + 1) * TILE / (double) height);
        wr.pos(u0 * sw, v1 * sh, 0).tex(u0, 1 - v1).endVertex();
        wr.pos(u1 * sw, v1 * sh, 0).tex(u1, 1 - v1).endVertex();
        wr.pos(u1 * sw, v0 * sh, 0).tex(u1, 1 - v0).endVertex();
        wr.pos(u0 * sw, v0 * sh, 0).tex(u0, 1 - v0).endVertex();
      }
    }
    tess.draw();
    fbo.unbindFramebufferTexture();
    GlStateManager.enableDepth();
    GlStateManager.enableAlpha();
    GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
  }
}
