package dev.replay.adapter;

/**
 * One chunk column. Holds the raw full-chunk body as this version's protocol lays it out.
 */
public final class ColumnData {
  /**
   * The sections that exist, as bits.
   *
   * <p>On 1.7.10 the upper 16 bits hold the add-bits mask.
   */
  public int mask;
  public byte[] raw;

  /**
   * The packed positions of the blocks which changed since the server sent the column.
   */
  public int[] changed = {};

  public static int pack(int x, int y, int z) {
    return y << 8 | (z & 15) << 4 | x & 15;
  }

  public static int packedX(int packed) {
    return packed & 15;
  }

  public static int packedY(int packed) {
    return packed >>> 8;
  }

  public static int packedZ(int packed) {
    return packed >>> 4 & 15;
  }
}
