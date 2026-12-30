package dev.replay.format;

import dev.replay.adapter.BlobId;
import dev.replay.adapter.ColumnData;
import java.io.Closeable;
import java.io.IOException;

/**
 * An open recording or clip. Reading is thread-safe.
 */
public interface ReplayFile extends Closeable {
  FileInfo info();

  /**
   * Returns the index of the last keyframe at or before this tick, or -1 if there is none.
   */
  int keyframeAtOrBefore(int tick);
  Keyframe keyframe(int tick) throws IOException;
  LogCursor cursor(int fromTick) throws IOException;
  ColumnData column(BlobId id) throws IOException;
}
