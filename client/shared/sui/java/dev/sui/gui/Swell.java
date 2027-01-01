package dev.sui.gui;

import dev.sui.sapphire.Gfx;
import dev.sui.sapphire.Mark;
import dev.sui.sapphire.Spring;

/**
 * The edges of a panel that swells out of the logo, or moves over from the panel of the last screen.
 *
 * <p>Only the edges bounce, and what is on the panel stays where it is. All lengths are in device pixels.
 */
public final class Swell {
  /**
   * How far the edges shoot past their place, and how long the light runs around them.
   */
  private static final double PAST = 16, LIGHT = 0.62;

  /**
   * The left, top, right and bottom edge.
   */
  private final Spring[] edges = new Spring[4];
  private final Spring cut = new Spring(0, 32, 1), shown = new Spring(1, 60, 1), dent = new Spring(0, 23, 0.32);
  private final double radius;
  private double startedAt = -9, hit;
  private boolean shaped, closing;
  private double scale = 1;

  /**
   * @param radius The radius of the corners at a scale of one.
   */
  public Swell(double radius) {
    this.radius = radius;
    for (int i = 0; i < 4; i++) edges[i] = new Spring(0, 26, 0.74);
  }

  /**
   * Swell out of the logo, wherever that is now.
   */
  public void open(double[] panel, double unit) {
    double[] seed = Emblem.seed();
    start(new double[] {seed[0] - seed[2], seed[1] - seed[2], seed[0] + seed[2], seed[1] + seed[2]}, panel, unit);
    shaped = true;
    cut.set(1).to(0, startedAt);
    shown.set(0).to(1, startedAt);
  }

  /**
   * Move over from another panel.
   */
  public void follow(double[] from, double[] panel, double unit) {
    start(from, panel, unit);
    shaped = false;
    cut.set(0);
    shown.set(1);
  }

  /**
   * Be at its place at once.
   */
  public void rest() {
    startedAt = -9;
    shaped = closing = false;
    shown.set(1);
  }

  private void start(double[] from, double[] to, double unit) {
    startedAt = hit = Emblem.time();
    scale = unit;
    closing = false;
    dent.set(0);
    for (int i = 0; i < 4; i++) edges[i].set(from[i]).to(to[i], startedAt, 26, Spring.damping(PAST, (to[i] - from[i]) / scale));
  }

  /**
   * Shrink back into a point, softly and without a bounce.
   */
  public void close(double x, double y) {
    double t = Emblem.time();
    shaped = closing = true;
    double side = 30 * scale;
    double[] to = {x - side, y - side, x + side, y + side};
    for (int i = 0; i < 4; i++) edges[i].to(to[i], t, 24, 1);
    cut.to(1, t, 24, 1);
  }

  /**
   * Returns the edges in this frame and lets the panel give in when the logo hits it.
   *
   * @param panel Where the panel belongs, which changes with the size of the window.
   */
  public double[] edges(double[] panel) {
    double t = Emblem.time(), since = Emblem.sinceHit();
    if (!closing) {
      for (int i = 0; i < 4; i++) if (edges[i].target() != panel[i]) edges[i].set(panel[i]);
      if (startedAt > 0 && since < 0.1 && t - since > hit) {
        hit = t;
        dent.kick(300 * scale, t - since);
      }
    }
    if (t - startedAt > 1.2 && !closing) {
      startedAt = -9;
      shaped = false;
      return panel;
    }
    double down = dent.at(t);
    return new double[] {edges[0].at(t), edges[1].at(t) + down, edges[2].at(t), edges[3].at(t) + 0.7 * down};
  }

  /**
   * Returns the part that two panels share.
   */
  public static double[] shared(double[] a, double[] b) {
    return new double[] {Math.max(a[0], b[0]), Math.max(a[1], b[1]), Math.min(a[2], b[2]), Math.min(a[3], b[3])};
  }

  /**
   * Returns the opacity of the panel.
   */
  public float shown() {
    double t = Math.max(0, Math.min(1, (shown.at(Emblem.time()) - 0.012) / 0.34));
    return (float) (t * t * (3 - 2 * t));
  }

  public boolean moving() {
    return startedAt >= 0 || closing;
  }

  /**
   * Whether the corners are still cut, which takes {@link #trim} after the panel was drawn.
   */
  public boolean shaped() {
    return shaped && moving();
  }

  /**
   * Cut everything drawn since {@link ScreenFade#behindPanel} to the shape of the panel, and draw its edge.
   */
  public void trim(double[] at, int color, double opacity) {
    double[][] shape = shape(at);
    ScreenFade.outside(shape);
    pixels(() -> Mark.line(shape, scale, color, opacity, 1));
  }

  /**
   * Draw the light that runs both ways around the panel after the logo hit it.
   */
  public void light(double[] at) {
    double t = Emblem.sinceHit() / LIGHT;
    if (t < 0 || t >= 1 || !moving() || closing) return;
    double[][] shape = shape(at);
    int n = shape.length, pieces = 22;
    double[] long_ = new double[n];
    double half = 0;
    for (int i = 0; i < n; i++) {
      double[] a = shape[i], b = shape[(i + 1) % n];
      half += (long_[i] = Math.hypot(b[0] - a[0], b[1] - a[1])) / 2;
    }
    double head = (1 - Math.pow(1 - t, 2.2)) * (half + 200 * scale), late = Math.max(0, Math.min(1, (t - 0.55) / 0.45)), faint = 1 - late * late * (3 - 2 * late);
    double tail = 320 * scale, all = half;
    pixels(() -> {
      for (int way = -1; way <= 1; way += 2)
        for (int i = 0; i < pieces; i++) {
          double from = head - tail * (i + 1) / pieces, to = head - tail * i / pieces;
          if (to <= 0 || from >= all) continue;
          double[] a = along(shape, long_, Math.max(0, from), way), b = along(shape, long_, Math.min(all, to), way);
          int alpha = (int) Math.round(230 * faint * Math.pow(1 - i / (double) pieces, 2));
          if (alpha > 2) dev.sui.sapphire.Soft.stroke((float) a[0], (float) a[1], (float) b[0], (float) b[1], (float) Math.max(1.5, 2.4 * scale), alpha << 24 | 0x78AFFF, 1);
        }
    });
  }

  private static double[] along(double[][] shape, double[] sides, double way, int step) {
    int n = shape.length, i = step > 0 ? 4 : 3;
    for (int guard = 0; guard < n; guard++) {
      int j = (i + step + n) % n;
      double side = sides[step > 0 ? i : j];
      if (way <= side) {
        double t = side == 0 ? 0 : way / side;
        return new double[] {shape[i][0] + (shape[j][0] - shape[i][0]) * t, shape[i][1] + (shape[j][1] - shape[i][1]) * t};
      }
      way -= side;
      i = j;
    }
    return shape[i];
  }

  private static void pixels(Runnable draw) {
    boolean cull = org.lwjgl.opengl.GL11.glIsEnabled(org.lwjgl.opengl.GL11.GL_CULL_FACE);
    if (cull) org.lwjgl.opengl.GL11.glDisable(org.lwjgl.opengl.GL11.GL_CULL_FACE);
    Gfx.push();
    Gfx.scale(1F / Gfx.guiScale());
    try {
      draw.run();
    } finally {
      Gfx.pop();
      if (cull) org.lwjgl.opengl.GL11.glEnable(org.lwjgl.opengl.GL11.GL_CULL_FACE);
    }
  }

  /**
   * Returns the outline: a box whose corners are round, or cut off while it is still close to the square of the logo.
   */
  private double[][] shape(double[] at) {
    double in = Math.max(0, Math.min(1, cut.at(Emblem.time()))), w = at[2] - at[0], h = at[3] - at[1];
    double round = Math.min(radius * scale, Math.min(w, h) / 2), t = Math.min(1, in / 0.25), soft = 0.5523 * (1 - t * t * (3 - 2 * t));
    double rx = Math.max(round, w / 2 * in), ry = Math.max(round, h / 2 * in);
    double[][] corners = {{at[0], at[1]}, {at[2], at[1]}, {at[2], at[3]}, {at[0], at[3]}}, out = new double[32][];
    for (int i = 0; i < 4; i++) {
      double x = corners[i][0], y = corners[i][1];
      double[] a = {x, y + (i < 2 ? ry : -ry)}, b = {x + (i % 3 == 0 ? rx : -rx), y};
      if (i % 2 == 1) {
        double[] other = a;
        a = b;
        b = other;
      }
      for (int j = 0; j < 8; j++) {
        double u = j / 7.0, m = 1 - u;
        double[] p = new double[2];
        for (int d = 0; d < 2; d++) {
          double c = d == 0 ? x : y;
          p[d] = m * m * m * a[d] + 3 * m * m * u * (a[d] + (c - a[d]) * soft) + 3 * m * u * u * (b[d] + (c - b[d]) * soft) + u * u * u * b[d];
        }
        out[i * 8 + j] = p;
      }
    }
    return out;
  }
}
