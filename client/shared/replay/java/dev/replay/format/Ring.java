package dev.replay.format;

/**
 * Keeps the last minutes in memory as whole segments.
 */
public interface Ring extends SegmentStore {
  /**
   * Set the limits. The newest two segments are always kept.
   */
  void limits(int wantedTicks, long capBytes);

  /**
   * Returns the first tick of the oldest segment, or -1 if empty.
   */
  int firstTick();
  int lastTick();
  long bytes();

  /**
   * Pin what a clip of this range needs. Returns null if the start is not covered by any segment.
   */
  ClipCut cut(int from, int to);
  void clear();
}
