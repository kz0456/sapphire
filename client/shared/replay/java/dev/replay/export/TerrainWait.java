package dev.replay.export;

/**
 * Decides whether a picture has to be drawn again because parts of the world are still being built.
 *
 * <p>Must be used from the client thread.
 */
final class TerrainWait {
  private static final long STUCK = 2_000_000_000L;
  private static final long MOST = 15_000_000_000L;
  private static final long HURRY = 200_000_000L;

  private long started;
  private long moved;
  private int fewest;
  private int inRow;
  private int timeouts;

  /**
   * Whether this picture is used as it is, so its other samples do not wait either.
   */
  private boolean gaveUp;

  void reset() {
    inRow = 0;
  }

  void newPicture() {
    started = 0;
    gaveUp = false;
  }

  /**
   * Whether the same moment should be drawn again later.
   *
   * @param pending The sections which are missing after drawing, or -1 if unknown.
   */
  boolean incomplete(int pending) {
    return incomplete(pending, System.nanoTime());
  }

  boolean incomplete(int pending, long now) {
    if (pending <= 0) {
      inRow = 0;
      started = 0;
      return false;
    }
    if (gaveUp) return false;
    if (started == 0) {
      started = moved = now;
      fewest = pending;
      return true;
    }
    if (pending < fewest) {
      fewest = pending;
      moved = now;
    }
    boolean givesUp = inRow >= 3 ? now - started > HURRY : now - moved > STUCK || now - started > MOST;
    if (!givesUp) return true;
    inRow++;
    timeouts++;
    gaveUp = true;
    return false;
  }

  /**
   * Returns how many pictures were used although they were incomplete.
   */
  int timeouts() {
    return timeouts;
  }
}
