package dev.replay.record;

import java.util.Arrays;

/**
 * Leaves out samples that lie on the straight line through the last two written ones.
 *
 * <p>The last sample left out is kept and written before the first one that leaves the line. This way, what is between two
 * written samples really was straight.
 */
final class SampleLine {
  /**
   * The results of {@link #offer}.
   */
  static final int LEFT_OUT = 0, WRITE = 1, WRITE_KEPT_FIRST = 2;

  private final float[] tolerance;
  private final float[] before, last;
  final float[] kept;
  private double beforeAt, lastAt;
  double keptAt;
  private int written;
  private boolean keeping;

  /**
   * Create a line.
   *
   * @param tolerance The allowed distance of each value.
   */
  SampleLine(float... tolerance) {
    this.tolerance = tolerance;
    before = new float[tolerance.length];
    last = new float[tolerance.length];
    kept = new float[tolerance.length];
  }

  void clear() {
    written = 0;
    keeping = false;
  }

  /**
   * Write the next sample no matter what it is.
   */
  void whole() {
    written = 0;
  }

  /**
   * Offer a sample.
   *
   * <p>Times must never go back. After {@code WRITE_KEPT_FIRST}, the caller writes {@code kept} at {@code keptAt} and then
   * this sample.
   */
  int offer(double at, float[] now) {
    if (written >= 1 && predicted(at, now)) {
      System.arraycopy(now, 0, kept, 0, now.length);
      keptAt = at;
      keeping = true;
      return LEFT_OUT;
    }
    boolean first = keeping && keptAt < at;
    if (first) wrote(keptAt, kept);
    wrote(at, now);
    keeping = false;
    return first ? WRITE_KEPT_FIRST : WRITE;
  }

  /**
   * Whether the sample that was left out last has to be written now.
   */
  boolean finish() {
    if (!keeping) return false;
    keeping = false;
    wrote(keptAt, kept);
    return true;
  }

  double lastAt() {
    return written == 0 ? Double.NEGATIVE_INFINITY : lastAt;
  }

  private boolean predicted(double at, float[] now) {
    if (at <= lastAt) return Arrays.equals(now, last);
    double along = written < 2 || lastAt <= beforeAt ? 0 : (at - lastAt) / (lastAt - beforeAt);
    for (int i = 0; i < now.length; i++) {
      double expected = last[i] + (last[i] - before[i]) * along;
      if (!(Math.abs(expected - now[i]) <= tolerance[i])) return false;
    }
    return true;
  }

  private void wrote(double at, float[] values) {
    System.arraycopy(last, 0, before, 0, last.length);
    beforeAt = lastAt;
    System.arraycopy(values, 0, last, 0, last.length);
    lastAt = at;
    if (written < 2) written++;
  }
}
