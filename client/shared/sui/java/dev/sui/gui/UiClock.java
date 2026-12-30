package dev.sui.gui;

/**
 * The clock the menus animate with.
 *
 * <p>It is the system clock in the game. A test tool can replace it with a stepped clock to replay the same motion frame
 * by frame.
 */
public final class UiClock {
  /**
   * The source of the time in nanoseconds. Only replaced by test tools.
   */
  public static java.util.function.LongSupplier source = System::nanoTime;

  private UiClock() {}

  public static long nanos() {
    return source.getAsLong();
  }

  public static long millis() {
    return source.getAsLong() / 1_000_000L;
  }
}
