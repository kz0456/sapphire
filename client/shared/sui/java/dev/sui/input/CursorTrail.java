package dev.sui.input;

/**
 * The recent positions of the free mouse cursor in window pixels, along with the times of its events.
 *
 * <p>Uses no game classes.
 */
public final class CursorTrail {
  /**
   * How many positions are kept.
   *
   * <p>A 1000 Hz mouse moves 50 times per tick, and an 8000 Hz one 400 times.
   */
  private static final int KEPT = 512;
  private static final long[] times = new long[KEPT];
  private static final int[] xs = new int[KEPT], ys = new int[KEPT];
  private static int count;

  private CursorTrail() {}

  public static void add(long time, int x, int y) {
    int i = count++ & KEPT - 1;
    times[i] = time;
    xs[i] = x;
    ys[i] = y;
  }

  public static void clear() {
    count = 0;
  }

  /**
   * Returns the index of the position the mouse had at a time, or -1 if that was before the oldest one.
   */
  public static int at(long time) {
    for (int i = count - 1; i >= 0 && i >= count - KEPT; i--) {
      if (times[i & KEPT - 1] <= time) return i & KEPT - 1;
    }
    return -1;
  }

  public static int x(int at) {
    return xs[at];
  }

  public static int y(int at) {
    return ys[at];
  }
}
