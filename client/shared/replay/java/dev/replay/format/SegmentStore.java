package dev.replay.format;

/**
 * Receives a running recording, either the ring or the file of a recording.
 *
 * <p>Must be used from one thread. Problems become the error of its owner.
 */
public interface SegmentStore {
  /**
   * Start a segment. Columns which are not stored yet are read from the source during the call.
   */
  void keyframe(int tick, byte[] state, ColumnTable columns, ColumnSource source);
  void block(int firstTick, int lastTick, byte[] deflated, int rawLength);
  void thumbnail(int tick, int w, int h, byte[] jpeg);
}
