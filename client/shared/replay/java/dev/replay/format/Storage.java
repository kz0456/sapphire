package dev.replay.format;

import java.io.File;
import java.io.IOException;

/**
 * Creates the parts of the file format.
 *
 * <p>Provided through {@code context.find(Storage.class)}.
 */
public interface Storage {
  /**
   * Open a file, which is never changed.
   *
   * <p>Can be called on any thread.
   */
  ReplayFile open(File file) throws IOException;
  RecordingFile create(File file, FileInfo info) throws IOException;
  Ring ring();
  LogWriter log(SegmentStore target);
  ChunkCopy chunkCopy();
}
