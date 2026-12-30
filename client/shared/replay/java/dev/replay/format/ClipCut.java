package dev.replay.format;

import java.io.Closeable;
import java.io.File;
import java.io.IOException;

/**
 * Pinned segments of a ring. These are released when it is closed.
 */
public interface ClipCut extends Closeable {
  /**
   * Write a complete file.
   *
   * <p>Can be called on any thread. The playable range is taken from {@code info}.
   */
  void write(File file, FileInfo info) throws IOException;
  @Override
  void close();
}
