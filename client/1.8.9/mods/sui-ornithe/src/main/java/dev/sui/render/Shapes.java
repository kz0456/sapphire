package dev.sui.render;

import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import org.lwjgl.opengl.GL11;

/**
 * Draws the HUD shapes that {@link Draw} does not have.
 */
public final class Shapes {
  private static final int STEPS = 6;
  private static final float[] COS = new float[STEPS + 1], SIN = new float[STEPS + 1];
  private static final float[] OUTER = new float[(STEPS + 1) * 8], INNER = new float[(STEPS + 1) * 8];

  static {
    for (int k = 0; k <= STEPS; k++) {
      double a = Math.toRadians(90.0 * k / STEPS);
      COS[k] = (float) Math.cos(a);
      SIN[k] = (float) Math.sin(a);
    }
  }

  /**
   * The GL cull state when the overlay started this frame.
   *
   * <p>Reading it for each box would stall the pipeline.
   */
  public static boolean overlayCull;

  private static boolean overlayStale = true;

  /**
   * Marks a new overlay pass.
   *
   * <p>The cull state is only read if an outline is drawn, as that makes the game wait.
   */
  public static void captureOverlayState() { overlayStale = true; }

  /**
   * Draws a border just inside the rounded box.
   */
  public static void roundedOutline(
      float left, float top, float right, float bottom, float radius, float thickness, int color) {
    if (right - left <= 0 || bottom - top <= 0 || thickness <= 0) return;
    float r = Math.max(0, Math.min(radius, Math.min((right - left) / 2, (bottom - top) / 2)));
    float ri = Math.max(0, r - thickness);
    int n = ring(OUTER, left, top, right, bottom, r);
    ring(INNER, left + thickness, top + thickness, right - thickness, bottom - thickness, ri);
    if (overlayStale) {
      overlayStale = false;
      overlayCull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
    }
    boolean cull = overlayCull;
    GlStateManager.disableCull();
    GlStateManager.disableTexture2D();
    GlStateManager.enableBlend();
    dev.sui.sapphire.Gfx.blendOver();
    GlStateManager.color(
        (color >>> 16 & 255) / 255f, (color >>> 8 & 255) / 255f, (color & 255) / 255f, (color >>> 24 & 255) / 255f);
    WorldRenderer wr = Tessellator.getInstance().getWorldRenderer();
    wr.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION);
    for (int i = 0; i < n; i += 2) {
      int j = (i + 2) % n;
      wr.pos(OUTER[i], OUTER[i + 1], 0).endVertex();
      wr.pos(INNER[i], INNER[i + 1], 0).endVertex();
      wr.pos(INNER[j], INNER[j + 1], 0).endVertex();
      wr.pos(OUTER[j], OUTER[j + 1], 0).endVertex();
    }
    Tessellator.getInstance().draw();
    GlStateManager.enableTexture2D();
    GlStateManager.color(1, 1, 1, 1);
    if (cull) GlStateManager.enableCull();
  }

  /**
   * How far down a shadow falls, and the number of rings that fade it out.
   */
  private static final float FALL = 2;
  private static final int RINGS = 10;

  /**
   * Returns how far {@link #shadow} reaches past the box.
   */
  public static float shadowReach(float size) { return size + FALL; }

  /**
   * Draws a soft shadow around a rounded box.
   *
   * <p>Nothing is drawn below the box itself, which would darken a see-through one.
   *
   * @param size How far the shadow fades out.
   */
  public static void shadow(float w, float h, float radius, float size, int color) {
    float r = Math.max(0, Math.min(radius, Math.min(w / 2, h / 2)));
    // like the box itself, which has hard corners and whole units below this
    if (r < .75f) {
      r = 0;
      w = (float) Math.ceil(w);
      h = (float) Math.ceil(h);
    }
    int n = ring(INNER, 0, 0, w, h, r), stride = Draw.stride(r);
    // the box has fewer corner points, and a gap to its straight pieces would show
    for (int corner = 0; corner < 4; corner++) for (int k = 0; k < STEPS; k++) {
      int from = k - k % stride, at = (corner * (STEPS + 1) + k) * 2, a = at - 2 * (k - from), b = a + 2 * stride;
      float part = (k - from) / (float) stride;
      INNER[at] = INNER[a] + (INNER[b] - INNER[a]) * part;
      INNER[at + 1] = INNER[a + 1] + (INNER[b + 1] - INNER[a + 1]) * part;
    }
    GlStateManager.disableTexture2D();
    GlStateManager.enableBlend();
    GlStateManager.disableAlpha();
    dev.sui.sapphire.Gfx.blendOver();
    GlStateManager.shadeModel(7425);
    WorldRenderer wr = Tessellator.getInstance().getWorldRenderer();
    wr.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
    float[] near = INNER, far = OUTER;
    for (int i = 1; i <= RINGS; i++) {
      float out = shadowReach(size) * i / RINGS;
      ring(far, -out, -out, w + out, h + out, r + out);
      for (int p = 0; p < n; p += 2) {
        int q = (p + 2) % n;
        shade(wr, near[p], near[p + 1], w, h, r, size, color);
        shade(wr, near[q], near[q + 1], w, h, r, size, color);
        shade(wr, far[q], far[q + 1], w, h, r, size, color);
        shade(wr, far[p], far[p + 1], w, h, r, size, color);
      }
      float[] swap = near;
      near = far;
      far = swap;
    }
    Tessellator.getInstance().draw();
    GlStateManager.shadeModel(7424);
    GlStateManager.enableAlpha();
    GlStateManager.enableTexture2D();
    GlStateManager.color(1, 1, 1, 1);
  }

  /**
   * Adds a point of the shadow, as dark as its distance to the lowered box makes it.
   */
  private static void shade(WorldRenderer wr, float x, float y, float w, float h, float r, float size, int color) {
    float dx = Math.abs(x - w / 2) - w / 2 + r, dy = Math.abs(y - FALL - h / 2) - h / 2 + r;
    float ax = Math.max(0, dx), ay = Math.max(0, dy);
    float distance = (float) Math.sqrt(ax * ax + ay * ay) + Math.min(0, Math.max(dx, dy)) - r;
    float s = Math.max(0, Math.min(1, (size - distance) / (2 * size)));
    wr.pos(x, y, 0).color(color >>> 16 & 255, color >>> 8 & 255, color & 255, Math.round((color >>> 24) * s * s * (3 - 2 * s))).endVertex();
  }

  /**
   * Writes the points of a rounded box, clockwise from the left end of the top left corner.
   */
  private static int ring(float[] out, float l, float t, float r, float b, float rad) {
    int n = 0;
    float cxl = l + rad, cxr = r - rad, cyt = t + rad, cyb = b - rad;
    for (int k = 0; k <= STEPS; k++) { out[n++] = cxl - COS[k] * rad; out[n++] = cyt - SIN[k] * rad; }
    for (int k = 0; k <= STEPS; k++) { out[n++] = cxr + SIN[k] * rad; out[n++] = cyt - COS[k] * rad; }
    for (int k = 0; k <= STEPS; k++) { out[n++] = cxr + COS[k] * rad; out[n++] = cyb + SIN[k] * rad; }
    for (int k = 0; k <= STEPS; k++) { out[n++] = cxl - SIN[k] * rad; out[n++] = cyb + COS[k] * rad; }
    return n;
  }

  private Shapes() {}
}
