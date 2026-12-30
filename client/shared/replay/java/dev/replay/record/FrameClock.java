package dev.replay.record;

/**
 * Finds out when sound frames began from the times they arrived.
 *
 * <p>A device delivers them late and unevenly, but never early.
 */
final class FrameClock {
  /**
   * The delay from which sound counts as lost.
   */
  private static final long HOLE = 100_000_000;

  /**
   * How slowly the clock follows a device whose second is slightly longer or shorter than the computer's.
   */
  private static final int SLOW = 64;

  private final long length;
  private long next = Long.MIN_VALUE;

  FrameClock(long length) {
    this.length = length;
  }

  /**
   * Returns when a frame began.
   *
   * @param seen The latest time it can have begun.
   */
  long frame(long seen) {
    long start = next;
    if (start == Long.MIN_VALUE || seen < start || seen - start > HOLE) start = seen;
    else start += (seen - start) / SLOW;
    next = start + length;
    return start;
  }
}
