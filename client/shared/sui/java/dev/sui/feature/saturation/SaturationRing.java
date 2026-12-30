package dev.sui.feature.saturation;

import java.awt.image.BufferedImage;

/**
 * A ring showing saturation around the outside of the hunger icons, which works with any resource pack.
 *
 * <p>Every slot draws the empty icon and then the full one, so the ring goes around both. Pixel art packs get a square
 * ring that follows their pixels. Smooth packs (soft alpha edges, or 64x and up) get a round, anti-aliased one that
 * follows the curve. The texture is built at the GUI scale (one texel per screen pixel), so it is never stretched or
 * squeezed.
 */
final class SaturationRing {
  private SaturationRing() {}

  static final int RGB = 0xFFD23C;

  /**
   * The size of the textures.
   *
   * <p>They cover the 9x9 icon plus one game pixel on every side, so they should be drawn at 11x11, one pixel above and
   * left of the icon.
   */
  static final int PAD = 1, SIZE = 9 + 2 * PAD;

  /**
   * The number of subsamples per texel side, for anti-aliasing.
   */
  private static final int SUB = 4;

  /**
   * Builds four textures, for a quarter, half, three quarters and a whole icon of saturation.
   *
   * @param res The GUI scale.
   */
  static BufferedImage[] build(BufferedImage icons, int res) {
    res = Math.max(1, Math.min(8, res));
    int s = Math.max(1, icons.getWidth() / 256), n = 9 * s;
    float[] a = new float[n * n];
    int partial = 0, solid = 0;
    for (int y = 0; y < n; y++)
      for (int x = 0; x < n; x++) {
        float v = Math.max(alpha(icons, 16 * s + x, 27 * s + y), alpha(icons, 52 * s + x, 27 * s + y));
        a[y * n + x] = v;
        if (v >= .875f) solid++;
        else if (v > .125f) partial++;
      }
    boolean smooth = s >= 4 || partial * 20 > partial + solid;
    Shape shape = new Shape(a, n, smooth);

    // a fine grid over the 11x11 game pixel area
    int f = res * SUB, g = SIZE * f;
    boolean[] own = new boolean[g * g], blocked = new boolean[g * g];
    for (int j = 0; j < g; j++)
      for (int i = 0; i < g; i++) {
        float gx = (i + .5f) / f - PAD, gy = (j + .5f) / f - PAD;
        boolean in = shape.in(gx, gy);
        own[j * g + i] = in;
        // the icons are 9 wide and 8 apart, so the neighbors overlap this ring. it must never cover them.
        blocked[j * g + i] = in || shape.in(gx - 8, gy) || shape.in(gx + 8, gy);
      }

    // the ring is half a game pixel thick, rounded to whole screen pixels (at least one)
    int reach = Math.max(1, Math.round(res / 2f)) * SUB;
    boolean[] near = new boolean[g * g];
    for (int j = 0; j < g; j++)
      for (int i = 0; i < g; i++) {
        if (!own[j * g + i] || !edge(own, g, i, j)) continue;
        for (int dy = -reach; dy <= reach; dy++)
          for (int dx = -reach; dx <= reach; dx++) {
            if (smooth && dx * dx + dy * dy > reach * reach) continue;
            int x = i + dx, y = j + dy;
            if (x >= 0 && y >= 0 && x < g && y < g) near[y * g + x] = true;
          }
      }

    int size = SIZE * res;
    int[] cover = new int[size * size];
    for (int y = 0; y < size; y++)
      for (int x = 0; x < size; x++) {
        int c = 0;
        for (int sy = 0; sy < SUB; sy++)
          for (int sx = 0; sx < SUB; sx++) {
            int k = (y * SUB + sy) * g + x * SUB + sx;
            if (near[k] && !blocked[k]) c++;
          }
        cover[y * size + x] = c;
      }

    BufferedImage[] out = new BufferedImage[4];
    for (int q = 1; q <= 4; q++) {
      // a part-filled icon keeps the right part of the ring, like vanilla's half icons. a full one also has its left
      // side.
      int keepFrom = q == 4 ? 0 : Math.round((PAD + 9 - 9 * q / 4f) * res);
      BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
      for (int y = 0; y < size; y++)
        for (int x = keepFrom; x < size; x++) {
          int c = cover[y * size + x];
          if (c > 0) img.setRGB(x, y, (c * 255 / (SUB * SUB)) << 24 | RGB);
        }
      out[q - 1] = img;
    }
    return out;
  }

  private static float alpha(BufferedImage image, int x, int y) {
    if (x < 0 || y < 0 || x >= image.getWidth() || y >= image.getHeight()) return 0;
    return (image.getRGB(x, y) >>> 24) / 255f;
  }

  /**
   * Whether a cell is inside with one of its four neighbors outside. Only these stamp the ring.
   */
  private static boolean edge(boolean[] own, int g, int i, int j) {
    return i == 0 || j == 0 || i == g - 1 || j == g - 1
        || !own[j * g + i - 1] || !own[j * g + i + 1] || !own[(j - 1) * g + i] || !own[(j + 1) * g + i];
  }

  /**
   * The outline of the icon in game pixels, from 0 to 9.
   *
   * <p>Pixel art is followed texel by texel. Otherwise this is a smooth contour through the alpha.
   */
  private static final class Shape {
    final float[] a;
    final int n;
    final boolean smooth;

    Shape(float[] a, int n, boolean smooth) {
      this.a = a;
      this.n = n;
      this.smooth = smooth;
    }

    boolean in(float gx, float gy) {
      if (gx < 0 || gy < 0 || gx >= 9 || gy >= 9) return false;
      float px = gx * n / 9f, py = gy * n / 9f;
      if (!smooth) return at((int) px, (int) py) > 32 / 255f;
      // bilinear through texel centers, cut at half alpha
      px -= .5f;
      py -= .5f;
      int x0 = (int) Math.floor(px), y0 = (int) Math.floor(py);
      float fx = px - x0, fy = py - y0;
      float top = at(x0, y0) * (1 - fx) + at(x0 + 1, y0) * fx;
      float bottom = at(x0, y0 + 1) * (1 - fx) + at(x0 + 1, y0 + 1) * fx;
      return top * (1 - fy) + bottom * fy >= .5f;
    }

    private float at(int x, int y) {
      return x < 0 || y < 0 || x >= n || y >= n ? 0 : a[y * n + x];
    }
  }
}
