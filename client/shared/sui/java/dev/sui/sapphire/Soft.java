package dev.sui.sapphire;

/**
 * Draws Sapphire's rounded rectangles with soft edges, outlines in three bands and the plates of the title screen's
 * buttons.
 *
 * <p>Coordinates are in whatever units the caller draws in.
 */
public final class Soft {
  private static final int STEPS = 12, POINTS = 4 * (STEPS + 1);
  private static final float[] X = new float[POINTS], Y = new float[POINTS];
  static {
    for (int i = 0; i < POINTS; i++) {
      double angle = Math.PI + Math.PI / 2 * (i / (STEPS + 1) + (i % (STEPS + 1)) / (double) STEPS);
      X[i] = (float) Math.cos(angle);
      Y[i] = (float) Math.sin(angle);
    }
  }

  private Soft() {}

  /**
   * Draw a button of the title screen, whose tint and outline in the accent color grow with {@code hot}.
   */
  public static void button(float x, float y, float w, float h, float hot, boolean primary, boolean focus, boolean enabled) {
    float r = Math.min(h * .3F, 5);
    shape(x, y, w, h, r, -.4F, .65F, Theme.INK, enabled ? .64F : .38F);
    if (hot > .002F) shape(x, y, w, h, r, -.4F, .65F, Theme.ACCENT, .28F * hot);
    if (focus) outline(x, y, w, h, r, 1, 0xFF000000 | Theme.ACCENT);
    else {
      outline(x, y, w, h, r, .5F, Math.round((primary ? 62 : 42) * (1 - hot)) << 24 | 0xFFFFFF);
      if (hot > .002F) outline(x, y, w, h, r, .5F, Math.round(217 * hot) << 24 | Theme.ACCENT);
    }
  }

  /**
   * Draw a filled rounded shape, grown by {@code edge} and fading out over {@code feather} beyond it.
   */
  public static void shape(float x, float y, float w, float h, float r, float edge, float feather, int rgb, float opacity) {
    if (w <= 0 || h <= 0 || opacity <= 0) return;
    r = Math.min(r, Math.min(w, h) / 2);
    float red = (rgb >> 16 & 255) / 255F, green = (rgb >> 8 & 255) / 255F, blue = (rgb & 255) / 255F;
    float cx = x + w / 2, cy = y + h / 2;
    Gfx.beginColor();
    for (int n = 0; n < POINTS; n++) {
      int i = n, j = (n + 1) % POINTS;
      float[] a = point(i, x, y, w, h, r, edge), b = point(j, x, y, w, h, r, edge);
      Gfx.vertex(cx, cy, red, green, blue, opacity);
      Gfx.vertex(b[0], b[1], red, green, blue, opacity);
      Gfx.vertex(a[0], a[1], red, green, blue, opacity);
      Gfx.vertex(a[0], a[1], red, green, blue, opacity);
      float[] ao = point(i, x, y, w, h, r, edge + feather), bo = point(j, x, y, w, h, r, edge + feather);
      Gfx.vertex(a[0], a[1], red, green, blue, opacity);
      Gfx.vertex(b[0], b[1], red, green, blue, opacity);
      Gfx.vertex(bo[0], bo[1], red, green, blue, 0);
      Gfx.vertex(ao[0], ao[1], red, green, blue, 0);
    }
    Gfx.endColor();
  }

  /**
   * Draw an outline inside the edge of a box, {@code thickness} wide and with soft edges of half a unit.
   */
  public static void outline(float x, float y, float w, float h, float radius, float thickness, int color) {
    float r = Math.min(radius, Math.min(w, h) / 2);
    float stroke = Math.min(thickness, r);
    float alpha = (color >>> 24) / 255F;
    if (alpha <= 0 || stroke <= 0) return;
    float red = (color >> 16 & 255) / 255F, green = (color >> 8 & 255) / 255F, blue = (color & 255) / 255F;
    Gfx.beginColor();
    for (int band = 0; band < 3; band++) {
      float inner = band == 0 ? -stroke - 0.5F : band == 1 ? -stroke : -0.25F;
      float outer = band == 0 ? -stroke : band == 1 ? -0.25F : 0.5F;
      float ai = band == 0 ? 0 : alpha, ao = band == 2 ? 0 : alpha;
      for (int n = 0; n < POINTS; n++) {
        int i = n, j = (n + 1) % POINTS;
        float[] p = point(i, x, y, w, h, r, Math.max(-r, inner)), q = point(j, x, y, w, h, r, Math.max(-r, inner));
        float[] po = point(i, x, y, w, h, r, outer), qo = point(j, x, y, w, h, r, outer);
        Gfx.vertex(p[0], p[1], red, green, blue, ai);
        Gfx.vertex(q[0], q[1], red, green, blue, ai);
        Gfx.vertex(qo[0], qo[1], red, green, blue, ao);
        Gfx.vertex(po[0], po[1], red, green, blue, ao);
      }
    }
    Gfx.endColor();
  }

  /**
   * Draw a rounded box which is solid up to one device pixel inside the edge, and antialiased from there.
   */
  public static void rounded(float x, float y, float w, float h, float r, int argb, float px) {
    if (w <= 0 || h <= 0 || argb >>> 24 == 0) return;
    float feather = Math.min(px, Math.min(w, h) / 2);
    shape(x, y, w, h, Math.max(0, Math.min(r, Math.min(w, h) / 2)), -feather, feather, argb & 0xFFFFFF, (argb >>> 24) / 255F);
  }

  /**
   * Draw an outline of one unit centered on the edge, antialiased on both sides.
   */
  public static void line(float x, float y, float w, float h, float r, int argb, float px) {
    if (w <= 0 || h <= 0 || argb >>> 24 == 0) return;
    r = Math.max(0, Math.min(r, Math.min(w, h) / 2));
    float feather = px, innerFeather = Math.min(0.5F, feather);
    float a = (argb >>> 24) / 255F;
    float red = (argb >> 16 & 255) / 255F, green = (argb >> 8 & 255) / 255F, blue = (argb & 255) / 255F;
    float[][] bands = {{-0.5F, -0.5F + innerFeather, 0, a}, {-0.5F + innerFeather, 0.5F - feather / 2, a, a},
        {0.5F - feather / 2, 0.5F + feather / 2, a, 0}};
    Gfx.beginColor();
    for (float[] band : bands) {
      if (band[1] <= band[0]) continue;
      for (int n = 0; n < POINTS; n++) {
        int i = n, j = (n + 1) % POINTS;
        float[] p = contour(i, x, y, w, h, r, band[0]), q = contour(j, x, y, w, h, r, band[0]);
        float[] po = contour(i, x, y, w, h, r, band[1]), qo = contour(j, x, y, w, h, r, band[1]);
        Gfx.vertex(p[0], p[1], red, green, blue, band[2]);
        Gfx.vertex(q[0], q[1], red, green, blue, band[2]);
        Gfx.vertex(qo[0], qo[1], red, green, blue, band[3]);
        Gfx.vertex(po[0], po[1], red, green, blue, band[3]);
      }
    }
    Gfx.endColor();
  }

  /**
   * Returns a point of the contour offset from the edge.
   *
   * <p>Corners become more square when inset.
   */
  private static float[] contour(int i, float x, float y, float w, float h, float r, float offset) {
    int corner = i / (STEPS + 1);
    float inset = Math.min(-offset, Math.min(w, h) / 2);
    float curve = Math.max(0, r - inset);
    float cx = x + (corner == 0 || corner == 3 ? inset + curve : w - inset - curve);
    float cy = y + (corner < 2 ? inset + curve : h - inset - curve);
    return new float[] {cx + X[i] * curve, cy + Y[i] * curve};
  }

  /**
   * Draw a square with softened corners standing on its tip.
   *
   * @param r The distance from its center to a tip.
   * @param degrees How far it is turned.
   */
  public static void gem(float cx, float cy, float r, float degrees, int argb, float px) {
    gem(cx, cy, r * 0.76F, r * 0.1824F, degrees, argb, px);
  }

  /**
   * Draw a gem from half the length of its side and the radius of its corners.
   */
  public static void gem(float cx, float cy, float half, float curve, float degrees, int argb, float px) {
    if (half <= 0 || argb >>> 24 == 0) return;
    float flat = half - curve, feather = Math.min(px, half);
    double turn = Math.toRadians(degrees + 45);
    float cos = (float) Math.cos(turn), sin = (float) Math.sin(turn);
    float a = (argb >>> 24) / 255F, red = (argb >> 16 & 255) / 255F, green = (argb >> 8 & 255) / 255F, blue = (argb & 255) / 255F;
    float[][] inner = new float[POINTS][], outer = new float[POINTS][];
    for (int i = 0; i < POINTS; i++) {
      int corner = i / (STEPS + 1);
      float x = corner == 0 || corner == 3 ? -flat : flat, y = corner < 2 ? -flat : flat;
      for (int ring = 0; ring < 2; ring++) {
        float reach = curve + (ring == 0 ? -feather / 2 : feather / 2);
        float px1 = x + X[i] * reach, py1 = y + Y[i] * reach;
        (ring == 0 ? inner : outer)[i] = new float[] {cx + px1 * cos - py1 * sin, cy + px1 * sin + py1 * cos};
      }
    }
    Gfx.beginColor();
    for (int i = 0; i < POINTS; i++) {
      int j = (i + 1) % POINTS;
      Gfx.vertex(cx, cy, red, green, blue, a);
      Gfx.vertex(inner[j][0], inner[j][1], red, green, blue, a);
      Gfx.vertex(inner[i][0], inner[i][1], red, green, blue, a);
      Gfx.vertex(inner[i][0], inner[i][1], red, green, blue, a);
      Gfx.vertex(inner[i][0], inner[i][1], red, green, blue, a);
      Gfx.vertex(inner[j][0], inner[j][1], red, green, blue, a);
      Gfx.vertex(outer[j][0], outer[j][1], red, green, blue, 0);
      Gfx.vertex(outer[i][0], outer[i][1], red, green, blue, 0);
    }
    Gfx.endColor();
  }

  /**
   * Draw a straight line with round ends at any angle.
   */
  public static void stroke(float x1, float y1, float x2, float y2, float width, int argb, float px) {
    if (width <= 0 || argb >>> 24 == 0) return;
    float a = (argb >>> 24) / 255F, red = (argb >> 16 & 255) / 255F, green = (argb >> 8 & 255) / 255F, blue = (argb & 255) / 255F;
    double along = Math.atan2(y2 - y1, x2 - x1);
    float feather = Math.min(px, width), in = (width - feather) / 2, out = (width + feather) / 2;
    float cx = (x1 + x2) / 2, cy = (y1 + y2) / 2;
    int points = 2 * (STEPS + 1);
    float[] dx = new float[points], dy = new float[points];
    for (int i = 0; i < points; i++) {
      double angle = along + Math.PI / 2 + Math.PI * (i / (STEPS + 1) + i % (STEPS + 1) / (double) STEPS);
      dx[i] = (float) Math.cos(angle);
      dy[i] = (float) Math.sin(angle);
    }
    Gfx.beginColor();
    for (int i = 0; i < points; i++) {
      int j = (i + 1) % points;
      float ix = i <= STEPS ? x1 : x2, iy = i <= STEPS ? y1 : y2, jx = j <= STEPS ? x1 : x2, jy = j <= STEPS ? y1 : y2;
      Gfx.vertex(cx, cy, red, green, blue, a);
      Gfx.vertex(jx + dx[j] * in, jy + dy[j] * in, red, green, blue, a);
      Gfx.vertex(ix + dx[i] * in, iy + dy[i] * in, red, green, blue, a);
      Gfx.vertex(cx, cy, red, green, blue, a);
      Gfx.vertex(ix + dx[i] * in, iy + dy[i] * in, red, green, blue, a);
      Gfx.vertex(jx + dx[j] * in, jy + dy[j] * in, red, green, blue, a);
      Gfx.vertex(jx + dx[j] * out, jy + dy[j] * out, red, green, blue, 0);
      Gfx.vertex(ix + dx[i] * out, iy + dy[i] * out, red, green, blue, 0);
    }
    Gfx.endColor();
  }

  /**
   * Draw a round glow that fades out towards its edge.
   */
  public static void glow(float cx, float cy, float r, int rgb, float opacity) {
    float red = (rgb >> 16 & 255) / 255F, green = (rgb >> 8 & 255) / 255F, blue = (rgb & 255) / 255F;
    int around = 40, rings = 8;
    Gfx.beginColor();
    for (int ring = 0; ring < rings; ring++) {
      float in = ring / (float) rings, out = (ring + 1) / (float) rings;
      float ai = opacity * (float) Math.pow(1 - in * in, 3), ao = opacity * (float) Math.pow(1 - out * out, 3);
      for (int i = 0; i < around; i++) {
        double a = 2 * Math.PI * i / around, b = 2 * Math.PI * (i + 1) / around;
        float ax = (float) Math.cos(a) * r, ay = (float) Math.sin(a) * r, bx = (float) Math.cos(b) * r, by = (float) Math.sin(b) * r;
        Gfx.vertex(cx + ax * in, cy + ay * in, red, green, blue, ai);
        Gfx.vertex(cx + bx * in, cy + by * in, red, green, blue, ai);
        Gfx.vertex(cx + bx * out, cy + by * out, red, green, blue, ao);
        Gfx.vertex(cx + ax * out, cy + ay * out, red, green, blue, ao);
      }
    }
    Gfx.endColor();
  }

  public static void rect(float x, float y, float w, float h, int argb) {
    float a = (argb >>> 24) / 255F;
    if (a <= 0 || w <= 0 || h <= 0) return;
    float red = (argb >> 16 & 255) / 255F, green = (argb >> 8 & 255) / 255F, blue = (argb & 255) / 255F;
    Gfx.beginColor();
    Gfx.vertex(x, y, red, green, blue, a);
    Gfx.vertex(x, y + h, red, green, blue, a);
    Gfx.vertex(x + w, y + h, red, green, blue, a);
    Gfx.vertex(x + w, y, red, green, blue, a);
    Gfx.endColor();
  }

  /**
   * Draw a vertical gradient between two ARGB colors.
   */
  public static void gradient(float x, float y, float w, float h, int top, int bottom) {
    Gfx.beginColor();
    Gfx.vertex(x, y, (top >> 16 & 255) / 255F, (top >> 8 & 255) / 255F, (top & 255) / 255F, (top >>> 24) / 255F);
    Gfx.vertex(x, y + h, (bottom >> 16 & 255) / 255F, (bottom >> 8 & 255) / 255F, (bottom & 255) / 255F, (bottom >>> 24) / 255F);
    Gfx.vertex(x + w, y + h, (bottom >> 16 & 255) / 255F, (bottom >> 8 & 255) / 255F, (bottom & 255) / 255F, (bottom >>> 24) / 255F);
    Gfx.vertex(x + w, y, (top >> 16 & 255) / 255F, (top >> 8 & 255) / 255F, (top & 255) / 255F, (top >>> 24) / 255F);
    Gfx.endColor();
  }

  private static float[] point(int i, float x, float y, float w, float h, float r, float spread) {
    int corner = i / (STEPS + 1);
    return new float[] {x + (corner == 0 || corner == 3 ? r : w - r) + X[i] * (r + spread),
        y + (corner < 2 ? r : h - r) + Y[i] * (r + spread)};
  }
}
