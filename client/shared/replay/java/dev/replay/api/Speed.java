package dev.replay.api;

/**
 * The playback speed as a reduced fraction from 1/10 to 8.
 */
public final class Speed extends Value {
  public static final Speed QUARTER = new Speed(1, 4);
  public static final Speed HALF = new Speed(1, 2);
  public static final Speed NORMAL = new Speed(1, 1);
  public static final Speed DOUBLE = new Speed(2, 1);
  public static final Speed QUADRUPLE = new Speed(4, 1);

  public final int num;
  public final int den;

  private Speed(int num, int den) {
    this.num = num;
    this.den = den;
  }

  /**
   * Create a speed, clamped from 1/10 to 8 and reduced.
   */
  public static Speed of(int num, int den) {
    if (num <= 0 || den <= 0) return NORMAL;
    if (num * 10L < den) return new Speed(1, 10);
    if (num > den * 8L) return new Speed(8, 1);
    int a = num, b = den;
    while (b != 0) {
      int rest = a % b;
      a = b;
      b = rest;
    }
    return new Speed(num / a, den / a);
  }

  @Override
  Object[] values() {
    return new Object[] {num, den};
  }
}
