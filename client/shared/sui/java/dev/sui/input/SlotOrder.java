package dev.sui.input;

/**
 * The hotbar keys of one tick in the order they were pressed.
 *
 * <p>The game reads all of them before the clicks of the tick and uses the higher slot if there are two. Throwing a pearl
 * and going back to the sword within one tick would then use the sword. Here, a key pressed after the last click waits
 * until the clicks are done, still in the same tick. Uses no game classes.
 */
public final class SlotOrder {
  private static final int KEPT = 16;
  private static final int[] slots = new int[KEPT];
  private static final long[] times = new long[KEPT];
  private static int count;
  private static boolean clicked;
  private static long lastClick;

  private SlotOrder() {}

  /**
   * Invoked when a new tick starts reading its input.
   */
  public static void tick() {
    count = 0;
    clicked = false;
  }

  /**
   * Add a click.
   *
   * @param time The time of the click itself in nanoseconds.
   */
  public static void click(long time) {
    if (!clicked || time > lastClick) lastClick = time;
    clicked = true;
  }

  /**
   * Add a hotbar key.
   *
   * @param time The time of the press itself in nanoseconds.
   */
  public static void slot(int slot, long time) {
    if (count == KEPT) return;
    slots[count] = slot;
    times[count++] = time;
  }

  /**
   * Whether this tick had a hotbar key.
   */
  public static boolean any() {
    return count > 0;
  }

  /**
   * Returns the slot the clicks of this tick use.
   *
   * <p>This is the last key that was not pressed after them, or the slot held before.
   */
  public static int forClicks(int before) {
    return last(false, before);
  }

  /**
   * Returns the slot to change to after the clicks, or -1.
   */
  public static int afterClicks() {
    return last(true, -1);
  }

  private static int last(boolean after, int none) {
    int slot = none;
    long time = Long.MIN_VALUE;
    for (int i = 0; i < count; i++) {
      if ((clicked && times[i] > lastClick) == after && times[i] >= time) {
        slot = slots[i];
        time = times[i];
      }
    }
    return slot;
  }
}
