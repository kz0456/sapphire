package dev.replay.adapter;

/**
 * The chunk columns a {@link WireAdapter} writes to.
 */
public interface ChunkStore {
  /**
   * Store a column.
   *
   * <p>This takes ownership of the array.
   */
  void put(int x, int z, int mask, byte[] raw);
  void remove(int x, int z);

  void clear(int dimension);
  int dimension();

  /**
   * Whether chunk bodies hold sky light, which is only the case in the overworld.
   */
  boolean sky();

  /**
   * Returns a column to be changed, or null if it is not loaded.
   *
   * <p>The caller changes {@code raw} or {@code mask}, then calls {@code edited} for each changed block.
   */
  ColumnData edit(int x, int z);
  void edited(int x, int z, int packedPosition);

  /**
   * Mark the copy of a column as one that can no longer be trusted.
   */
  void unknown(int x, int z);
}
