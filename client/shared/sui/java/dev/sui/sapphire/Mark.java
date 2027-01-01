package dev.sui.sapphire;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/**
 * Draws the logo as two flat halves that can turn, part and stretch.
 *
 * <p>The halves can also become the camera of Clips or join into the play button.
 */
public final class Mark {
  /**
   * The corners of the bolt between the halves, each as a point of the left and one of the right half.
   */
  private static final double[][] BOLT = {{344, 113, 374, 143}, {175, 198, 269, 196}, {184, 236, 324, 196}, {277, 236, 379, 196}, {135, 365, 163, 394}};
  private static final double[][] LEFT = {{268, 37}, {256, 32}, {244, 37}, {37, 244}, {32, 256}, {37, 268}};
  private static final double[][] RIGHT = {{475, 244}, {480, 256}, {475, 268}, {268, 475}, {256, 480}, {244, 475}};

  /**
   * How much of the square around the logo it fills.
   */
  private static final double RIM = 0.875;

  /**
   * The size of the camera's picture as a share of the logo's, and the side of the play button.
   */
  public static final float CAMERA = 0.85F, BUTTON = (float) (RIM / Math.sqrt(2));

  /**
   * The body and the lens of the camera, as the middle of their lines.
   */
  private static final double[][][] ICON = {body(), lens()};

  /**
   * Which corner of each half goes to which corner of the camera.
   */
  private static final int[][][] PAIRS = {{{0, 4}, {2, 19}, {5, 14}, {7, 9}}, {{0, 0}, {2, 2}, {5, 6}, {7, 9}}};

  /**
   * What is drawn. The roll is in radians, and the other values are shares from 0 to 1.
   */
  public double x, y, size, roll, gap, fuse, camera, stretchX, stretchY, alpha = 1;
  public boolean playing;

  /**
   * How far the camera has become the play button as one piece, from 0 to 1, or a negative value to draw the halves.
   */
  public double press = -1;

  private double cos, sin, along, across, lean, tilt, half;

  private static double[][] body() {
    List<double[]> out = new ArrayList<>();
    double[][] corners = {{14, 8, -0.5}, {14, 16, 0}, {4, 16, 0.5}, {4, 8, 1}};
    for (double[] c : corners)
      for (int i = 0; i < 5; i++) {
        double angle = Math.PI * (c[2] + i / 8.0);
        out.add(new double[] {c[0] + 2 * Math.cos(angle), c[1] + 2 * Math.sin(angle)});
      }
    return placed(out.toArray(new double[0][]));
  }

  private static double[][] lens() {
    return placed(new double[][] {{16, 10.5}, {21.25, 7.44}, {21.6, 7.4}, {21.9, 7.58}, {22, 7.87}, {22, 16.07}, {21.87, 16.37}, {21.55, 16.55},
        {21.22, 16.48}, {16, 13}});
  }

  private static double[][] placed(double[][] line) {
    for (double[] p : line) {
      p[0] = (p[0] - 12) * CAMERA / 12;
      p[1] = (p[1] - 12) * CAMERA / 12;
    }
    return line;
  }

  private static double mix(double a, double b, double t) {
    return a + (b - a) * t;
  }

  static double smooth(double from, double to, double x) {
    x = Math.max(0, Math.min(1, (x - from) / (to - from)));
    return x * x * (3 - 2 * x);
  }

  private static double[] unit(double x, double y) {
    return new double[] {(x - 256) / 256, (y - 256) / 256};
  }

  /**
   * Returns the outline of a half, whose side of the bolt closes as they fuse.
   */
  private static double[][] half(int side, double fuse) {
    double[][] out = new double[11][], rim = side == 0 ? LEFT : RIGHT;
    for (int i = 0; i < 5; i++) {
      double[] b = BOLT[i];
      double[] p = unit(mix(b[side * 2], (b[0] + b[2]) / 2, fuse), mix(b[side * 2 + 1], (b[1] + b[3]) / 2, fuse));
      out[i == 0 ? 0 : 11 - i] = p;
    }
    for (int i = 0; i < 6; i++) out[i + 1] = unit(rim[i][0], rim[i][1]);
    return out;
  }

  private static double[][] walk(double[][] line, int from, int to, int step) {
    List<double[]> out = new ArrayList<>();
    out.add(line[from]);
    for (int i = from; i != to; ) out.add(line[i = (i + step + line.length) % line.length]);
    return out.toArray(new double[0][]);
  }

  private static double[] shares(double[][] line) {
    double[] at = new double[line.length];
    for (int i = 1; i < line.length; i++) at[i] = at[i - 1] + Math.hypot(line[i][0] - line[i - 1][0], line[i][1] - line[i - 1][1]);
    double all = at[line.length - 1];
    for (int i = 0; i < at.length; i++) at[i] /= all == 0 ? 1 : all;
    return at;
  }

  private static double[] on(double[][] line, double[] at, double u) {
    int i = 0;
    while (i < line.length - 2 && at[i + 1] < u) i++;
    double gap = at[i + 1] - at[i], t = Math.max(0, Math.min(1, (u - at[i]) / (gap == 0 ? 1 : gap)));
    return new double[] {mix(line[i][0], line[i + 1][0], t), mix(line[i][1], line[i + 1][1], t)};
  }

  /**
   * Returns the outline of a half on its way to its part of the camera.
   */
  private static double[][] morph(double[][] line, int side, double t) {
    List<double[]> out = new ArrayList<>();
    int[][] pairs = PAIRS[side];
    for (int i = 0; i < pairs.length; i++) {
      int[] a = pairs[i], b = pairs[(i + 1) % pairs.length];
      double[][] from = walk(line, a[0], b[0], 1), to = walk(ICON[side], a[1], b[1], side == 0 ? -1 : 1);
      double[] fromAt = shares(from), toAt = shares(to);
      TreeSet<Double> steps = new TreeSet<>();
      for (double u : fromAt) steps.add(u);
      for (double u : toAt) steps.add(u);
      for (double u : steps) {
        if (u > 0.9999) continue;
        double[] p = on(from, fromAt, u), q = on(to, toAt, u);
        out.add(new double[] {mix(p[0], q[0], t), mix(p[1], q[1], t)});
      }
    }
    return out.toArray(new double[0][]);
  }

  /**
   * Returns a point of the unstretched, unturned logo as it is on screen.
   */
  private double[] place(double px, double py, boolean turned) {
    double tx = turned ? px * cos - py * sin : px, ty = turned ? px * sin + py * cos : py;
    double u = (tx * lean + ty * tilt) * along, v = (ty * lean - tx * tilt) * across;
    return new double[] {x + (u * lean - v * tilt) * half, y + (u * tilt + v * lean) * half};
  }

  private double[][] place(double[][] line, double dx, double dy, boolean turned) {
    double[][] out = new double[line.length][];
    for (int i = 0; i < line.length; i++) out[i] = place(line[i][0] + dx, line[i][1] + dy, turned);
    return out;
  }

  /**
   * Draw the logo with antialiased edges.
   *
   * @param px The size of a device pixel.
   */
  public void draw(float px) {
    half = size / 2;
    if (half < px / 2 || alpha <= 0) return;
    double pull = Math.min(0.07, Math.hypot(stretchX, stretchY)), angle = Math.atan2(stretchY, stretchX) / 2;
    lean = Math.cos(angle);
    tilt = Math.sin(angle);
    along = 1 + pull;
    across = 1 / along;
    cos = Math.cos(roll);
    sin = Math.sin(roll);
    if (press >= 0) {
      pressed(Math.min(1, press), px);
      return;
    }
    double solid = 1 - smooth(0.88, 1, fuse);
    if (solid > 0) halves(solid * alpha, px);
    double button = smooth(0.55, 0.9, fuse);
    if (button > 0) button(button, px);
  }

  private void halves(double opacity, float px) {
    int color = blend(Theme.ACCENT, Theme.ACCENT_SOFT, camera);
    double gapX = mix(Math.sqrt(0.5), 1, camera), gapY = mix(Math.sqrt(0.5), 0, camera);
    for (int side = 0; side < 2; side++) {
      double[][] line = half(side, fuse);
      if (camera > 0.002) line = morph(line, side, camera);
      double out = (side == 0 ? -1 : 1) * (gap + 0.1 * Math.sin(Math.PI * camera));
      double[][] at = place(line, gapX * out, gapY * out, true);
      double stroke = camera > 0.002 ? size * CAMERA / 24 * camera : 0;
      // a window opens in the middle of each part until only its line is left
      double open = smooth(0.48, 1, camera);
      if (open > 0.002) frame(at, stroke, open, color, opacity, px);
      else fill(at, stroke, color, opacity, px);
    }
  }

  /**
   * Draw the camera whose body fills and becomes the plate of the play button, while its lens slides in.
   */
  private void pressed(double t, float px) {
    double side = BUTTON, curve = 0.41, stroke = size * CAMERA / 24, width = stroke * (1 - t);
    int color = blend(Theme.ACCENT_SOFT, Theme.ACCENT, t);
    double[][] body = new double[20][];
    for (int i = 0; i < 20; i++) {
      // the same corners in the same order as in body()
      int corner = i / 5;
      double angle = Math.PI * ((corner - 1) / 2.0 + i % 5 / 8.0), bx = corner < 2 ? 1 : -1, by = corner == 1 || corner == 2 ? 1 : -1;
      body[i] = new double[] {mix(ICON[0][i][0], bx * (side - curve) + curve * Math.cos(angle), t),
          mix(ICON[0][i][1], by * (side - curve) + curve * Math.sin(angle), t)};
    }
    double lens = 1 - smooth(0, 0.5, t), filled = smooth(0.05, 0.6, t);
    if (lens > 0.02) {
      double[][] line = new double[ICON[1].length][];
      double anchor = ICON[1][0][0];
      for (int i = 0; i < line.length; i++) line[i] = new double[] {anchor + (ICON[1][i][0] - anchor) * lens - 0.1 * (1 - lens), ICON[1][i][1] * lens};
      stroke(place(line, 0, 0, false), stroke * lens, color, alpha, px);
    }
    double[][] at = place(body, 0, 0, false);
    fill(at, width, color, alpha * filled, px);
    if (filled < 1) stroke(at, width, color, alpha, px);
    sign(smooth(0.45, 0.95, t), mix(0.6, 1, smooth(0.45, 1, t)), px);
  }

  /**
   * Draw a line along an outline, {@code width} to either side of it.
   */
  private static void stroke(double[][] line, double width, int rgb, double opacity, float px) {
    // one that is thinner than a pixel gets fainter instead
    double reach = Math.max(width, px / 2);
    opacity *= width / reach;
    double[][] in = grown(line, px / 2 - reach), out = grown(line, reach - px / 2);
    Gfx.beginColor();
    band(grown(line, -reach - px / 2), in, rgb, 0, opacity);
    band(in, out, rgb, opacity, opacity);
    band(out, grown(line, reach + px / 2), rgb, opacity, 0);
    Gfx.endColor();
  }

  private void button(double shown, float px) {
    double side = BUTTON, curve = mix(0.07, 0.4, shown);
    double[][] box = new double[24][];
    for (int i = 0; i < 24; i++) {
      int corner = i / 6;
      double angle = (corner + i % 6 / 5.0) * Math.PI / 2;
      double bx = (corner == 0 || corner == 3 ? 1 : -1) * (side - curve) + curve * Math.cos(angle);
      double by = (corner < 2 ? 1 : -1) * (side - curve) + curve * Math.sin(angle);
      box[i] = new double[] {(bx + by) * Math.sqrt(0.5), (by - bx) * Math.sqrt(0.5)};
    }
    fill(place(box, 0, 0, true), 0, Theme.ACCENT, alpha * shown, px);
    sign(smooth(0.7, 1, fuse), 1, px);
  }

  /**
   * Draw the sign for play or pause on the button.
   */
  private void sign(double shown, double scale, float px) {
    double[][][] parts = playing
        ? new double[][][] {{{-0.17, -0.19}, {-0.06, -0.19}, {-0.06, 0.19}, {-0.17, 0.19}}, {{0.06, -0.19}, {0.17, -0.19}, {0.17, 0.19}, {0.06, 0.19}}}
        : new double[][][] {{{-0.113, -0.162}, {0.181, 0}, {-0.113, 0.162}}};
    for (double[][] part : parts) {
      for (double[] p : part) {
        p[0] *= scale;
        p[1] *= scale;
      }
      fill(place(part, 0, 0, false), playing ? 0 : half * 0.035 * scale, Theme.INK, alpha * shown, px);
    }
  }

  private static int blend(int from, int to, double t) {
    int out = 0;
    for (int shift = 0; shift <= 16; shift += 8) out |= (int) Math.round(mix(from >> shift & 255, to >> shift & 255, t)) << shift;
    return out;
  }

  /**
   * Returns an outline moved outwards, or inwards if {@code by} is negative.
   */
  private static double[][] grown(double[][] line, double by) {
    int n = line.length;
    double area = 0;
    for (int i = 0; i < n; i++) area += line[i][0] * line[(i + 1) % n][1] - line[(i + 1) % n][0] * line[i][1];
    double way = area > 0 ? by : -by;
    double[][] out = new double[n][];
    for (int i = 0; i < n; i++) {
      double[] a = line[(i + n - 1) % n], p = line[i], b = line[(i + 1) % n];
      double ax = p[0] - a[0], ay = p[1] - a[1], bx = b[0] - p[0], by2 = b[1] - p[1];
      double al = Math.max(1e-6, Math.hypot(ax, ay)), bl = Math.max(1e-6, Math.hypot(bx, by2));
      double nx = ay / al + by2 / bl, ny = -ax / al - bx / bl, square = nx * nx + ny * ny;
      // a very sharp corner would reach out too far
      double reach = way * 2 / Math.max(1, square);
      out[i] = new double[] {p[0] + nx * reach, p[1] + ny * reach};
    }
    return out;
  }

  private static void vertex(double[] p, int rgb, double opacity) {
    Gfx.vertex((float) p[0], (float) p[1], (rgb >> 16 & 255) / 255F, (rgb >> 8 & 255) / 255F, (rgb & 255) / 255F, (float) opacity);
  }

  private static void band(double[][] in, double[][] out, int rgb, double inner, double outer) {
    for (int i = 0; i < in.length; i++) {
      int j = (i + 1) % in.length;
      vertex(in[i], rgb, inner);
      vertex(in[j], rgb, inner);
      vertex(out[j], rgb, outer);
      vertex(out[i], rgb, outer);
    }
  }

  /**
   * Draw a filled outline of any shape.
   */
  public static void fill(double[][] line, double grow, int rgb, double opacity, float px) {
    if (opacity <= 0.002) return;
    double[][] in = grown(line, grow - px / 2), out = grown(line, grow + px / 2);
    Gfx.beginColor();
    for (int[] t : triangles(in)) {
      vertex(in[t[0]], rgb, opacity);
      vertex(in[t[1]], rgb, opacity);
      vertex(in[t[2]], rgb, opacity);
      vertex(in[t[2]], rgb, opacity);
    }
    band(in, out, rgb, opacity, 0);
    Gfx.endColor();
  }

  /**
   * Draw an outline with a window in its middle.
   */
  private static void frame(double[][] line, double grow, double open, int rgb, double opacity, float px) {
    double mx = 0, my = 0;
    for (double[] p : line) {
      mx += p[0] / line.length;
      my += p[1] / line.length;
    }
    double[][] hole = new double[line.length][], far = grown(line, -grow - px / 2), near = grown(line, -grow + px / 2);
    double[][] edge = new double[line.length][];
    for (int i = 0; i < line.length; i++) {
      hole[i] = new double[] {mix(mx, far[i][0], open), mix(my, far[i][1], open)};
      edge[i] = new double[] {mix(mx, near[i][0], open), mix(my, near[i][1], open)};
    }
    double[][] in = grown(line, grow - px / 2), out = grown(line, grow + px / 2);
    Gfx.beginColor();
    band(hole, edge, rgb, 0, opacity);
    band(edge, in, rgb, opacity, opacity);
    band(in, out, rgb, opacity, 0);
    Gfx.endColor();
  }

  /**
   * Returns the corners of the triangles that make up a shape, by cutting off one corner after the other.
   */
  private static List<int[]> triangles(double[][] line) {
    List<Integer> left = new ArrayList<>();
    for (int i = 0; i < line.length; i++) left.add(i);
    double area = 0;
    for (int i = 0; i < line.length; i++) area += cross(new double[2], line[i], line[(i + 1) % line.length]);
    List<int[]> out = new ArrayList<>();
    while (left.size() > 3) {
      boolean cut = false;
      for (int i = 0; i < left.size() && !cut; i++) {
        int a = left.get((i + left.size() - 1) % left.size()), b = left.get(i), c = left.get((i + 1) % left.size());
        if (cross(line[a], line[b], line[c]) * area <= 0) continue;
        boolean clear = true;
        for (int other : left) if (other != a && other != b && other != c && inside(line[other], line[a], line[b], line[c], area)) clear = false;
        if (!clear) continue;
        out.add(new int[] {a, b, c});
        left.remove(i);
        cut = true;
      }
      // only a line without an area is left
      if (!cut) break;
    }
    if (left.size() == 3) out.add(new int[] {left.get(0), left.get(1), left.get(2)});
    return out;
  }

  private static double cross(double[] a, double[] b, double[] c) {
    return (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0]);
  }

  private static boolean inside(double[] p, double[] a, double[] b, double[] c, double area) {
    return cross(a, b, p) * area >= 0 && cross(b, c, p) * area >= 0 && cross(c, a, p) * area >= 0;
  }

  /**
   * Draw a square on its tip, as a line.
   */
  public static void diamond(double x, double y, double r, double width, int rgb, double opacity, float px) {
    line(new double[][] {{x, y - r}, {x + r, y}, {x, y + r}, {x - r, y}}, width, rgb, opacity, px);
  }

  public static void line(double[][] line, double width, int rgb, double opacity, float px) {
    if (opacity <= 0.002) return;
    double out = Math.max(width, px) / 2;
    Gfx.beginColor();
    band(grown(line, -out - px / 2), grown(line, -out + px / 2), rgb, 0, opacity);
    band(grown(line, -out + px / 2), grown(line, out - px / 2), rgb, opacity, opacity);
    band(grown(line, out - px / 2), grown(line, out + px / 2), rgb, opacity, 0);
    Gfx.endColor();
  }
}
