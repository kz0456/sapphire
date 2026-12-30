package dev.replay.format;

import java.io.Closeable;
import java.io.IOException;

/**
 * Walks through the log.
 *
 * <p>The buffer is valid until the next call of {@code next()}. {@code cursor(T)} starts right after the {@code TICK}
 * entry that ended tick T. If the file is damaged, there is a {@code BREAK} entry and the walk continues at the next
 * keyframe.
 */
public interface LogCursor extends Closeable {
  boolean next() throws IOException;
  int type();

  /**
   * Returns the last finished tick, or the entry's own for a {@code TICK}.
   */
  int tick();

  /**
   * Returns the time inside the tick, or -1 if the type has none.
   */
  int sub();
  boolean inTick();

  /**
   * Returns the payload without what {@link #sub()} and {@code inTick()} tell.
   *
   * <p>This is the raw packet for a {@code PACKET}, and leaves out the advance for a {@code TICK}.
   */
  byte[] buffer();
  int offset();
  int length();
}
