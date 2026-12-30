package dev.sui.feature.zoom;

/**
 * An animated value between 0 (no zoom) and 1 (full zoom), driven by the client tick counter.
 *
 * <p>A new target starts from whatever the value is at that moment, so changing direction half way never jumps.
 *
 * <p>Every curve but Glide shapes the magnification. Glide shapes the view angle instead: each tick closes the same share
 * of what is left, and the frames in between run straight from one tick's value to the next.
 */
final class ZoomRamp {
  static final String GLIDE = "Glide";

  /**
   * The names of the curves in menu order. The index is what {@link #shape} works with.
   */
  static final String[] CURVES = {
      "Instant", "Linear",
      "Sine in", "Sine out", "Sine in-out",
      "Quad in", "Quad out", "Quad in-out",
      "Cubic in", "Cubic out", "Cubic in-out",
      "Expo in", "Expo out", "Expo in-out",
      GLIDE};
  private static final int GLIDE_INDEX = 14;

  /**
   * How much is left of a glide when its time is up. This is little enough to finish immediately.
   */
  private static final double GLIDE_REST_BITS = 16;

  private float from, to;
  private long startTick;
  private float lengthTicks;
  private int curve = 1;

  /**
   * The share of the remaining way that is still left after one tick. Only used for Glide.
   */
  private double keep;

  /**
   * Returns the value at a tick plus a part of the next one.
   */
  float at(long tick, float partial) {
    if (lengthTicks <= 0f) return to;
    float elapsed = tick - startTick + partial;
    if (elapsed >= lengthTicks) return to;
    if (elapsed <= 0f) return from;
    if (curve == GLIDE_INDEX) {
      int whole = (int) elapsed;
      double left = Math.pow(keep, whole);
      double gap = left + (left * keep - left) * (elapsed - whole);
      return (float) (to + (from - to) * gap);
    }
    return from + (to - from) * shape(curve, elapsed / lengthTicks);
  }

  float target() {
    return to;
  }

  boolean settled(long tick) {
    return lengthTicks <= 0f || tick - startTick >= lengthTicks;
  }

  /**
   * Whether the value stands for the view angle (Glide) instead of the magnification.
   */
  boolean viewAngle() {
    return curve == GLIDE_INDEX;
  }

  /**
   * Starts moving towards a target.
   *
   * @param goal The target value.
   * @param seconds How long a full trip from 0 to 1 takes. A shorter one takes proportionally less.
   */
  void aim(long tick, float goal, float seconds, String curveName) {
    aim(tick, goal, seconds, curveName, 1f);
  }

  /**
   * Starts moving towards a target, for a value which is turned into a magnification of up to {@code full}.
   *
   * <p>When the new curve reads the value differently from the old one, the value is converted so the picture does not
   * jump.
   *
   * @see #aim(long, float, float, String)
   */
  void aim(long tick, float goal, float seconds, String curveName, float full) {
    float now = at(tick, 0f);
    int shapeIndex = indexOf(curveName);
    boolean angle = shapeIndex == GLIDE_INDEX;
    if (angle != viewAngle() && full > 1.0001f && now > 0f && now < 1f) {
      float size = magnification(full, now, viewAngle());
      now = angle ? (1f - 1f / size) / (1f - 1f / full) : (size - 1f) / (full - 1f);
    }
    from = now;
    to = goal;
    startTick = tick;
    curve = shapeIndex;
    if (angle) {
      // a glide closes the same share every tick whatever the distance, and has practically arrived after its time.
      lengthTicks = seconds * 20f;
      keep = lengthTicks < 0.5f ? 0 : Math.pow(2, -GLIDE_REST_BITS / lengthTicks);
    } else {
      float span = Math.abs(goal - now);
      lengthTicks = shapeIndex == 0 ? 0f : seconds * 20f * span;
    }
    if (lengthTicks < 0.5f) lengthTicks = 0f;
  }

  /**
   * Returns the magnification a value stands for when 1 means {@code full}.
   */
  static float magnification(float full, float value, boolean viewAngle) {
    if (viewAngle) return 1f / (1f + (1f / full - 1f) * value);
    return 1f + (full - 1f) * value;
  }

  /**
   * Stops any motion and moves to a value immediately.
   */
  void jump(float value) {
    from = to = value;
    lengthTicks = 0f;
  }

  private static int indexOf(String name) {
    for (int i = 0; i < CURVES.length; i++) if (CURVES[i].equals(name)) return i;
    return 1;
  }

  /**
   * Applies an easing curve to linear progress from 0 to 1.
   */
  static float shape(int curve, float t) {
    double x = t;
    double y;
    if (curve == 0) y = 1;
    else if (curve == 1) y = x;
    else if (curve == 2) y = 1 - Math.cos(x * Math.PI / 2);
    else if (curve == 3) y = Math.sin(x * Math.PI / 2);
    else if (curve == 4) y = (1 - Math.cos(Math.PI * x)) / 2;
    else if (curve == 5) y = x * x;
    else if (curve == 6) y = 1 - (1 - x) * (1 - x);
    else if (curve == 7) y = x < 0.5 ? 2 * x * x : 1 - Math.pow(2 - 2 * x, 2) / 2;
    else if (curve == 8) y = x * x * x;
    else if (curve == 9) y = 1 - Math.pow(1 - x, 3);
    else if (curve == 10) y = x < 0.5 ? 4 * x * x * x : 1 - Math.pow(2 - 2 * x, 3) / 2;
    else if (curve == 11) y = expoIn(x);
    else if (curve == 12) y = 1 - expoIn(1 - x);
    else if (curve == 13) y = x < 0.5 ? expoIn(2 * x) / 2 : 1 - expoIn(2 - 2 * x) / 2;
    else y = x;
    return (float) y;
  }

  /**
   * An exponential rise, pinned to 0 and 1 at the ends.
   */
  private static double expoIn(double x) {
    return x <= 0 ? 0 : x >= 1 ? 1 : Math.pow(2, 10 * x - 10);
  }
}
