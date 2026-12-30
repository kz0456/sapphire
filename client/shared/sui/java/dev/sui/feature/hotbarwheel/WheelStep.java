package dev.sui.feature.hotbarwheel;

/**
 * Calculates where the hotbar selection lands after one mouse wheel event.
 *
 * <p>Uses no game classes, so the plain Java checks can exercise every combination of options.
 */
public final class WheelStep {
  /**
   * The number of hotbar slots, whose indices are 0 to 8.
   */
  public static final int SLOTS = 9;

  private WheelStep() {}

  /**
   * Returns the slot after a wheel event.
   *
   * @param slot The selected slot before the event, from 0 to 8.
   * @param delta The raw wheel delta. Positive is wheel up, which normally walks towards slot 0.
   * @param locked Whether the wheel never changes the slot.
   * @param flipped Whether wheel up walks towards slot 8 instead.
   * @param clamped Whether to stop at slot 0 / 8 instead of wrapping to the other end.
   * @return The slot after the event. This is at most one slot away from {@code slot}, regardless of the size of {@code
   *     delta}.
   */
  public static int apply(int slot, int delta, boolean locked, boolean flipped, boolean clamped) {
    if (locked || delta == 0) return slot;
    int step = delta > 0 ? -1 : 1;
    if (flipped) step = -step;
    int target = slot + step;
    if (clamped) {
      if (target < 0) return 0;
      if (target >= SLOTS) return SLOTS - 1;
      return target;
    }
    return ((target % SLOTS) + SLOTS) % SLOTS;
  }
}
