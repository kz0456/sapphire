package dev.sui.sapphire;

/**
 * A value pulled to its target by a damped spring.
 *
 * <p>It is solved for any moment instead of in steps, so the path is the same at every frame rate. A new target keeps
 * the place and the speed, which lets any motion turn around halfway.
 */
public final class Spring {
  private double target, rate, damping, since, gap, push;

  /**
   * The seconds that {@link #ease} takes, or 0 while this is a spring.
   */
  private double span;

  /**
   * @param rate How fast it swings, in radians per second.
   * @param damping The share of critical damping. It never overshoots at 1.
   */
  public Spring(double value, double rate, double damping) {
    target = value;
    this.rate = rate;
    this.damping = damping;
  }

  public double at(double time) {
    double d = Math.max(0, time - since);
    if (gap == 0 && push == 0) return target;
    if (span > 0) {
      double u = Math.min(1, d / span), cube = u * u * u;
      return target + gap * (1 + cube * (-10 + u * (15 - 6 * u))) + push * (u + cube * (-6 + u * (8 - 3 * u)));
    }
    if (damping >= 1) return target + Math.exp(-rate * d) * (gap + push * d);
    double turn = rate * Math.sqrt(1 - damping * damping);
    return target + Math.exp(-damping * rate * d) * (gap * Math.cos(turn * d) + push * Math.sin(turn * d));
  }

  public double speed(double time) {
    double d = Math.max(0, time - since);
    if (gap == 0 && push == 0) return 0;
    if (span > 0) {
      double u = Math.min(1, d / span), square = u * u;
      return (gap * 30 * square * (-1 + u * (2 - u)) + push * (1 + square * (-18 + u * (32 - 15 * u)))) / span;
    }
    if (damping >= 1) return Math.exp(-rate * d) * (push - rate * (gap + push * d));
    double turn = rate * Math.sqrt(1 - damping * damping), cos = Math.cos(turn * d), sin = Math.sin(turn * d);
    return Math.exp(-damping * rate * d) * (turn * (push * cos - gap * sin) - damping * rate * (gap * cos + push * sin));
  }

  /**
   * Returns where it is heading.
   */
  public double target() {
    return target;
  }

  /**
   * Continue from another place and speed.
   */
  public Spring from(double value, double speed, double time) {
    since = time;
    span = 0;
    gap = value - target;
    push = damping >= 1 ? speed + rate * gap : (speed + damping * rate * gap) / (rate * Math.sqrt(1 - damping * damping));
    return this;
  }

  public Spring to(double next, double time, double rate, double damping) {
    double value = at(time), speed = speed(time);
    target = next;
    this.rate = rate;
    this.damping = damping;
    return from(value, speed, time);
  }

  public Spring to(double next, double time) {
    return to(next, time, rate, damping);
  }

  /**
   * Move to a target in a fixed time, with a soft start and end and without shooting past it.
   *
   * <p>This keeps the speed it has, like a spring does.
   */
  public Spring ease(double next, double time, double seconds) {
    double value = at(time), speed = speed(time);
    target = next;
    since = time;
    gap = value - next;
    push = speed * seconds;
    span = seconds;
    return this;
  }

  public Spring kick(double speed, double time) {
    return from(at(time), speed(time) + speed, time);
  }

  /**
   * Move it and its target without disturbing its motion.
   */
  public void shift(double by) {
    target += by;
  }

  /**
   * Put it to rest on a value.
   */
  public Spring set(double value) {
    target = value;
    gap = push = 0;
    return this;
  }

  /**
   * Returns the damping that lets a spring shoot {@code past} its target after a way of {@code far}.
   *
   * <p>Short and long ways then bounce alike.
   */
  public static double damping(double past, double far) {
    double share = Math.log(Math.max(0.0008, Math.min(0.5, past / Math.max(1, Math.abs(far)))));
    return -share / Math.sqrt(Math.PI * Math.PI + share * share);
  }
}
