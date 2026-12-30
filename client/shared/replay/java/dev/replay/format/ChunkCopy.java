package dev.replay.format;

import dev.replay.adapter.ChunkStore;

/**
 * The recorder's own copy of the loaded chunks.
 *
 * <p>Playback uses it to know what is loaded. Must be used from one thread.
 */
public interface ChunkCopy extends ChunkStore, ColumnSource {
  /**
   * Returns what is currently loaded. Columns which cannot be trusted are left out.
   */
  ColumnTable table();
  int unknownColumns();
  long bytes();
}
