package dev.sui.sapphire;

/**
 * A value that moves to its target along a cubic Bezier curve, which is .25,.1,.25,1 by default.
 *
 * <p>It turns around from where it is with a shorter duration.
 */
public final class Motion {
  private double from, target, reversingStart, duration, shortening = 1;
  private final double[] curve;
  private long started;
  private static final double[] QUICK = {.1, .8, .3, 1};

  /**
   * How much earlier than its first frame a highlight begins, which makes it visible at once.
   */
  private static final long HEAD_START = 14_000_000;

  /**
   * Create a motion for something that lights up on hover.
   */
  public static Motion light() {
    return new Motion(0, QUICK);
  }

  public double light(boolean on, long now) {
    double next = on ? 1 : 0;
    if (next == target) return value(now);
    update(next, on ? Theme.HOVER : Theme.HOVER_OUT, now);
    started -= HEAD_START;
    return value(now);
  }

  public Motion(double value) {
    this(value, null);
  }

  public Motion(double value, double[] timing) {
    from = target = reversingStart = value;
    boolean empty = timing == null || timing[0] == 0 && timing[1] == 0 && timing[2] == 0 && timing[3] == 0;
    curve = empty ? null : timing.clone();
  }

  private static double clamp(double value) {
    return Math.max(0, Math.min(1, value));
  }

  private static double bezier(double value, double first, double second) {
    double inverse = 1 - value;
    return 3 * inverse * inverse * value * first + 3 * inverse * value * value * second + value * value * value;
  }

  public static double ease(double time, double[] curve) {
    time = clamp(time);
    if (time == 0 || time == 1) return time;
    double x1 = curve == null ? 0.25 : curve[0], y1 = curve == null ? 0.1 : curve[1];
    double x2 = curve == null ? 0.25 : curve[2], y2 = curve == null ? 1 : curve[3];
    double low = 0, high = 1;
    for (int i = 0; i < 24; i++) {
      double value = (low + high) / 2;
      if (bezier(value, x1, x2) < time) low = value;
      else high = value;
    }
    return bezier((low + high) / 2, y1, y2);
  }

  private double progress(long now) {
    if (duration <= 0) return 1;
    return ease((now - started) / 1000000000.0 / duration, curve);
  }

  public double value(long now) {
    return from + (target - from) * progress(now);
  }

  public void reset(double next) {
    from = target = reversingStart = next;
    duration = 0;
    shortening = 1;
  }

  public double update(double next, double seconds, long now) {
    if (next == target) return value(now);
    double eased = progress(now);
    double current = from + (target - from) * eased;
    boolean reversing = eased < 1 && next == reversingStart;
    shortening = reversing ? clamp(Math.abs(eased * shortening + 1 - shortening)) : 1;
    reversingStart = reversing ? target : current;
    from = current;
    target = next;
    duration = seconds * shortening;
    started = now;
    return duration <= 0 ? target : current;
  }
}
