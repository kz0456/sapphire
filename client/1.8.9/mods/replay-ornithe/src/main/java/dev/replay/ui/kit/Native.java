package dev.replay.ui.kit;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;

/**
 * The game calls of the screens that differ between versions.
 */
public final class Native {
  private Native() {}

  /**
   * Handles the keys that work on every screen, such as F11 and screenshots.
   */
  static void gameKeys(Minecraft mc) {
    mc.dispatchKeypresses();
  }

  /**
   * Moves and scales what is drawn until {@link #back}, ready for text.
   */
  public static void place(float x, float y, float scale) {
    GlStateManager.pushMatrix();
    GlStateManager.translate(x, y, 0);
    GlStateManager.scale(scale, scale, 1);
    GlStateManager.enableBlend();
    GlStateManager.enableTexture2D();
  }

  public static void back() {
    GlStateManager.popMatrix();
    GlStateManager.color(1, 1, 1, 1);
  }

  /**
   * Begins quads of the texture with this id.
   */
  static void beginImage(int texture, int argb) {
    GlStateManager.enableTexture2D();
    GlStateManager.enableBlend();
    GlStateManager.disableAlpha();
    GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
    GlStateManager.bindTexture(texture);
    GlStateManager.color((argb >>> 16 & 255) / 255f, (argb >>> 8 & 255) / 255f, (argb & 255) / 255f, (argb >>> 24) / 255f);
    Tessellator.getInstance().getWorldRenderer().begin(7, DefaultVertexFormats.POSITION_TEX);
  }

  static void vertex(float x, float y, float u, float v) {
    Tessellator.getInstance().getWorldRenderer().pos(x, y, 0).tex(u, v).endVertex();
  }

  static void endImage() {
    Tessellator.getInstance().draw();
    GlStateManager.enableAlpha();
    GlStateManager.color(1, 1, 1, 1);
  }
}
