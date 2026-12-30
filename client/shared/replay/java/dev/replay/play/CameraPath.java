package dev.replay.play;

import dev.replay.api.CameraKey;
import dev.replay.api.CameraPose;
import dev.replay.api.PathStyle;
import java.util.List;

/**
 * The movement of the camera between the keys of a clip.
 *
 * <p>The look direction is interpolated as a rotation, so it stays calm at straight up and down. The horizon stays level
 * between level keys.
 */
public final class CameraPath {
  /**
   * How far a curve may leave the range of the keys around it, as a share of the distance between its two keys.
   */
  private static final double OVERSHOOT = 0.1;
  private static final int X = 0, Y = 1, Z = 2, FOV = 3, ROLL = 4, CHANNELS = 5;

  private final CameraKey[] keys;
  private final PathStyle style;

  /**
   * The channels of each key.
   */
  private final double[][] at;

  /**
   * The change of the channels per tick at each key.
   */
  private final double[][] speed;

  /**
   * The direction of each key without its roll.
   */
  private final double[][] look;

  /**
   * The rotation at each key, in radians per tick around the camera's own axes.
   */
  private final double[][] turning;

  /**
   * Create a path.
   *
   * @param path The keys sorted by tick, with at most one per tick.
   */
  public CameraPath(List<CameraKey> path, PathStyle style) {
    keys = path.toArray(new CameraKey[0]);
    this.style = style;
    int n = keys.length;
    at = new double[n][];
    speed = new double[n][CHANNELS];
    look = new double[n][];
    turning = new double[n][3];
    for (int i = 0; i < n; i++) {
      CameraPose p = keys[i].pose;
      double roll = i > 0 && joined(i - 1) ? at[i - 1][ROLL] + Turn.wrap(p.roll - at[i - 1][ROLL]) : p.roll;
      at[i] = new double[] {p.x, p.y, p.z, p.fov, roll};
      look[i] = Turn.of(p.yaw, p.pitch, 0);
    }
    if (style == PathStyle.LINEAR) return;
    for (int i = 0; i < n; i++) tangents(i);
    calm();
  }

  public boolean isEmpty() {
    return keys.length == 0;
  }

  /**
   * Returns the camera at a tick, or null for the player's view.
   *
   * @param player The live view of that moment, needed while gliding from or to it. The glide counts as the player's
   *     view without it.
   */
  public CameraPose at(double tick, CameraPose player) {
    if (keys.length == 0) return null;
    int i = 0;
    while (i + 1 < keys.length && keys[i + 1].tick <= tick) i++;
    CameraKey a = keys[i];
    if (tick <= a.tick || i + 1 == keys.length) return a.playerView ? null : a.pose;
    double s = ease(a.easing, (tick - a.tick) / (keys[i + 1].tick - a.tick));
    if (joined(i)) return style == PathStyle.LINEAR ? mix(a.pose, keys[i + 1].pose, s) : curve(i, s);
    if (!glides(i)) return a.playerView ? null : a.pose;
    if (player == null) return null;
    return a.playerView ? mix(player, keys[i + 1].pose, s) : mix(a.pose, player, s);
  }

  /**
   * Whether the keys {@code i} and {@code i + 1} are the ends of one curve.
   *
   * <p>A cut ends the curve, so that places on its two sides do not affect each other.
   */
  private boolean joined(int i) {
    return i >= 0 && i + 1 < keys.length && !keys[i].playerView && !keys[i + 1].playerView
        && keys[i].easing != CameraKey.Easing.CUT;
  }

  private boolean glides(int i) {
    return keys[i].playerView != keys[i + 1].playerView && keys[i].easing != CameraKey.Easing.CUT
        && keys[i].easing != CameraKey.Easing.LINEAR;
  }

  static double ease(CameraKey.Easing easing, double t) {
    double u = 1 - t;
    switch (easing) {
      case IN: return t * t * t;
      case OUT: return 1 - u * u * u;
      case IN_OUT: return t < 0.5 ? 4 * t * t * t : 1 - 4 * u * u * u;
      case CUT: return 0;
      default: return t;
    }
  }

  private void tangents(int i) {
    boolean before = joined(i - 1), after = joined(i);
    if (!before && !after || !(before && after) && style == PathStyle.SMOOTH) return;
    int from = before ? i - 1 : i, to = after ? i + 1 : i;
    double ticks = keys[to].tick - keys[from].tick;
    for (int c = 0; c < CHANNELS; c++) speed[i][c] = (at[to][c] - at[from][c]) / ticks;
    double[] ahead = Turn.log(look[i], look[to]), behind = Turn.log(look[i], look[from]);
    for (int c = 0; c < 3; c++) turning[i][c] = (ahead[c] - behind[c]) / ticks;
  }

  /**
   * Slow the camera down at keys where a curve would swing out too far.
   *
   * <p>Both sides of a key keep the same speed.
   */
  private void calm() {
    boolean changed = true;
    for (int round = 0; changed; round++) {
      changed = false;
      for (int i = 0; i + 1 < keys.length; i++) {
        if (!joined(i)) continue;
        double ticks = keys[i + 1].tick - keys[i].tick;
        int first = joined(i - 1) ? i - 1 : i, last = joined(i + 1) ? i + 2 : i + 1;
        for (int c = 0; c < CHANNELS; c++) {
          double lo = Math.min(at[first][c], at[last][c]), hi = Math.max(at[first][c], at[last][c]);
          double k = scale(at[i][c], at[i + 1][c], speed[i][c] * ticks, speed[i + 1][c] * ticks, lo, hi, round);
          if (k == 1) continue;
          speed[i][c] *= k;
          speed[i + 1][c] *= k;
          changed = true;
        }
        double[] way = Turn.log(look[i], look[i + 1]), end = Turn.change(way, turning[i + 1]);
        double[] before = Turn.log(look[i], look[first]), after = Turn.log(look[i], look[last]);
        double k = 1;
        for (int c = 0; c < 3; c++)
          k = Math.min(k, scale(0, way[c], turning[i][c] * ticks, end[c] * ticks, Math.min(before[c], after[c]),
              Math.max(before[c], after[c]), round));
        if (k == 1) continue;
        for (int c = 0; c < 3; c++) {
          turning[i][c] *= k;
          turning[i + 1][c] *= k;
        }
        changed = true;
      }
    }
  }

  /**
   * Returns the factor for both tangents that keeps the curve in range, or 1 if it already is.
   */
  private static double scale(double a, double b, double m0, double m1, double lo, double hi, int round) {
    double slack = OVERSHOOT * Math.abs(b - a) + 1e-9 * Math.max(1, Math.max(Math.abs(a), Math.abs(b)));
    lo = Math.min(lo, Math.min(a, b)) - slack;
    hi = Math.max(hi, Math.max(a, b)) + slack;
    if (inside(a, b, m0, m1, lo, hi)) return 1;
    if (round >= 12) return 0;
    double good = 0, bad = 1;
    for (int i = 0; i < 20; i++) {
      double k = (good + bad) / 2;
      if (inside(a, b, m0 * k, m1 * k, lo, hi)) good = k;
      else bad = k;
    }
    return good;
  }

  private static boolean inside(double a, double b, double m0, double m1, double lo, double hi) {
    double cube = 2 * a - 2 * b + m0 + m1, square = 3 * b - 3 * a - 2 * m0 - m1;
    double root = square * square - 3 * cube * m0;
    if (root < 0) return true;
    root = Math.sqrt(root);
    // both places where the curve turns, in the form that also works for a parabola
    double q = -(square + (square < 0 ? -root : root));
    return fits(q / (3 * cube), a, b, m0, m1, lo, hi) && fits(m0 / q, a, b, m0, m1, lo, hi);
  }

  private static boolean fits(double s, double a, double b, double m0, double m1, double lo, double hi) {
    if (!(s > 0 && s < 1)) return true;
    double v = hermite(s, a, b, m0, m1);
    return v >= lo && v <= hi;
  }

  private static double hermite(double s, double a, double b, double m0, double m1) {
    double s2 = s * s, s3 = s2 * s;
    return a + (3 * s2 - 2 * s3) * (b - a) + (s3 - 2 * s2 + s) * m0 + (s3 - s2) * m1;
  }

  private CameraPose curve(int i, double s) {
    if (s <= 0) return keys[i].pose;
    if (s >= 1) return keys[i + 1].pose;
    double ticks = keys[i + 1].tick - keys[i].tick;
    double[] v = new double[CHANNELS];
    for (int c = 0; c < CHANNELS; c++)
      v[c] = hermite(s, at[i][c], at[i + 1][c], speed[i][c] * ticks, speed[i + 1][c] * ticks);
    double[] way = Turn.log(look[i], look[i + 1]), end = Turn.change(way, turning[i + 1]), turn = new double[3];
    for (int c = 0; c < 3; c++) turn[c] = hermite(s, 0, way[c], turning[i][c] * ticks, end[c] * ticks);
    return pose(v[X], v[Y], v[Z], Turn.exp(look[i], turn), v[ROLL], v[FOV]);
  }

  /**
   * Returns a pose on the straight line from {@code a} to {@code b}.
   */
  static CameraPose mix(CameraPose a, CameraPose b, double s) {
    if (s <= 0) return a;
    if (s >= 1) return b;
    double[] from = Turn.of(a.yaw, a.pitch, 0), turn = Turn.log(from, Turn.of(b.yaw, b.pitch, 0));
    for (int c = 0; c < 3; c++) turn[c] *= s;
    return pose(a.x + (b.x - a.x) * s, a.y + (b.y - a.y) * s, a.z + (b.z - a.z) * s, Turn.exp(from, turn),
        a.roll + Turn.wrap(b.roll - a.roll) * s, a.fov + (b.fov - a.fov) * s);
  }

  /**
   * Create a pose from a direction.
   *
   * <p>The tilt which the shortest turn brings along is removed where a horizon can be seen, and kept near the poles.
   */
  private static CameraPose pose(double x, double y, double z, double[] look, double roll, double fov) {
    double[] angles = Turn.angles(look);
    double level = Math.max(0, Math.min(1, (Math.cos(Math.toRadians(angles[1])) - 0.15) / 0.35));
    level = level * level * (3 - 2 * level);
    return new CameraPose(x, y, z, (float) angles[0], (float) angles[1],
        (float) (roll + (1 - level) * angles[2]), (float) fov);
  }
}
