package dev.replay.format;

/**
 * Collects entries into blocks and passes each finished one to its {@link SegmentStore}.
 */
public interface LogWriter extends LogSink {
  /**
   * Set the current tick after a keyframe.
   */
  void at(int tick);

  /**
   * End the open block.
   *
   * <p>Used before a keyframe, and when a clip needs everything up to now.
   */
  void flush();
}
