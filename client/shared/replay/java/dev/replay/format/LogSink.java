package dev.replay.format;

/**
 * Receives log entries in the order they happened.
 *
 * <p>The tick advances with {@code TICK} entries. Must be used from one thread.
 */
public interface LogSink {
  void entry(int type, byte[] buf, int off, int len);
  void packet(int tick, int sub, boolean inTick, byte[] bytes);
}
