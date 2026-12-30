package dev.sui.sapphire;

/**
 * The light behind the splash screen, which is a low glow rising from the bottom edge.
 */
public final class Prism {
  public static final float LOGO_RADIUS = 52, LOGO_LIFT = 22;
  private static final long ORIGIN = System.nanoTime();
  private static final int STEPS = 64;
  private static final float[] SX = new float[STEPS + 1], SY = new float[STEPS + 1];
  static {
    for (int i = 0; i <= STEPS; i++) {
      double angle = 2 * Math.PI * i / STEPS;
      SX[i] = (float) Math.cos(angle);
      SY[i] = (float) Math.sin(angle);
    }
  }

  private Prism() {}

  public static float splashScale(float width, float height) {
    return Math.max(1, Math.min(width / 640F, height / 360F));
  }

  public static void draw(float x, float y, float w, float h, float opacity) {
    double time = (System.nanoTime() - ORIGIN) / 1e9;
    glow(x, y, w, h, .5F + .10F * (float) Math.sin(time * .45), 1.12F, .72F, .62F, Theme.ACCENT,
        (.13F + .03F * (float) Math.sin(time * .7)) * opacity);
  }

  /**
   * Draw a radial glow in five bands.
   *
   * <p>The center and radii are fractions of the box.
   */
  private static void glow(float bx, float by, float bw, float bh, float x, float y, float rx, float ry, int rgb, float alpha) {
    float red = (rgb >> 16 & 255) / 255F, green = (rgb >> 8 & 255) / 255F, blue = (rgb & 255) / 255F;
    Gfx.beginColor();
    for (int band = 0; band < 5; band++) {
      float inner = band / 5F, outer = (band + 1) / 5F;
      float ai = alpha * falloff(inner), ao = alpha * falloff(outer);
      for (int i = 0; i < STEPS; i++) {
        float x0 = bx + bw * (x + rx * inner * SX[i]), y0 = by + bh * (y + ry * inner * SY[i]);
        float x1 = bx + bw * (x + rx * inner * SX[i + 1]), y1 = by + bh * (y + ry * inner * SY[i + 1]);
        float x2 = bx + bw * (x + rx * outer * SX[i + 1]), y2 = by + bh * (y + ry * outer * SY[i + 1]);
        float x3 = bx + bw * (x + rx * outer * SX[i]), y3 = by + bh * (y + ry * outer * SY[i]);
        Gfx.vertex(x0, y0, red, green, blue, ai);
        Gfx.vertex(x1, y1, red, green, blue, ai);
        Gfx.vertex(x2, y2, red, green, blue, ao);
        Gfx.vertex(x3, y3, red, green, blue, ao);
      }
    }
    Gfx.endColor();
  }

  private static float falloff(float r) {
    float t = 1 - r * r;
    return t * t * t;
  }
}
