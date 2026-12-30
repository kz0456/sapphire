package dev.replay.format;

import dev.replay.adapter.BlobId;

/**
 * The loaded columns with their body and the positions which changed.
 *
 * <p>See {@code ColumnData.pack}.
 */
public final class ColumnTable {
  public boolean sky;
  public int[] x = {}, z = {};
  public BlobId[] blob = {};
  public int[][] changed = {};
}
