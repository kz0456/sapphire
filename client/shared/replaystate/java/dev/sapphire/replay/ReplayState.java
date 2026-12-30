package dev.sapphire.replay;

/**
 * Tells every module that a replay is running, and provides a replay clock.
 *
 * <p>Written only by the replay engine, on the client thread. Compiled into each mod that reads it, always from this one
 * source. The jars share a class loader, so the first copy is the only one.
 */
public final class ReplayState {
  private ReplayState() {}

  /**
   * Whether a replay world is open. This is set from before it loads until after it is unloaded.
   */
  public static volatile boolean active;

  /**
   * Whether frames are being rendered for a video file. Implies {@link #active}.
   */
  public static volatile boolean exporting;

  /**
   * Whether the client thread is inside a replay tick or drawing the replay picture (not the UI around it).
   */
  public static volatile boolean scene;

  /**
   * Whether the clip on screen sets its own time of day, in which case Time Changer should not interfere.
   */
  public static volatile boolean clipTime;

  /**
   * Incremented at open, close and every jump in time. Histories (CPS, cooldowns, combos) should be dropped when it
   * changes.
   */
  public static volatile int generation;

  /**
   * Seconds between two pictures while {@link #scene} is set, for motion blur. 0 means the wall clock should be used.
   */
  public static volatile double frameSeconds;

  /**
   * The replay time.
   *
   * <p>This always goes forward, even when the user seeks back. Only an export restarts it, along with a new generation.
   */
  public static volatile long clockNanos;

  /**
   * Returns the current time in nanoseconds. Must be called on the client thread.
   */
  public static long nanos() {
    return scene ? clockNanos : System.nanoTime();
  }

  /**
   * Returns the current time in milliseconds. Must be called on the client thread.
   */
  public static long millis() {
    return scene ? clockNanos / 1_000_000L : System.currentTimeMillis();
  }
}
