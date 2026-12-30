package dev.replay.format;

import java.io.IOException;

/**
 * The file of a running recording.
 */
public interface RecordingFile extends SegmentStore {
  long bytes();

  /**
   * Returns the first write error, or null if there is none.
   *
   * <p>After an error everything except finishing and deleting is ignored.
   */
  IOException problem();
  void finish(FileInfo info) throws IOException;
  void delete();
}
