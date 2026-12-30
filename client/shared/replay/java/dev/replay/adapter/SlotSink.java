package dev.replay.adapter;

public interface SlotSink {
  /**
   * Receive the item of a slot in network format.
   *
   * @param slot -1 for the cursor, 0 to 44 for the player's inventory, or a value of {@code container(window, index)}.
   */
  void slot(int slot, byte[] item);

  static int container(int window, int index) {
    return 1 << 24 | (window & 0xFF) << 12 | index & 0xFFF;
  }
}
