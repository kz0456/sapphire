package dev.sui.feature.hitfix;

/**
 * The local player's hurt timer as 1.7.10 shows it without HitFix, for the damage tilt.
 *
 * <p>1.7.10 applies packets at the start of each tick, so the timer of a hit is counted down once before the first frame.
 * A hit that HitFix applies between ticks would be drawn from its full timer, with the slow first part of the tilt.
 * While such a hit waits for the next tick, the tilt keeps the timer it had.
 *
 * <p>Hits and knockback still arrive early.
 */
public final class HurtClock {
  private boolean holding;
  private int held;

  /**
   * Invoked when a HitFix step changed the hurt timer.
   *
   * @param betweenTicks Whether the step ran before a frame, where 1.7.10 applies nothing.
   */
  public void drained(int before, int after, boolean betweenTicks) {
    if (betweenTicks && after > before && !holding) {
      holding = true;
      held = before;
    }
  }

  /**
   * Invoked when a client tick starts, from where 1.7.10 would have applied the hit too.
   */
  public void tickStart() {
    holding = false;
  }

  /**
   * Returns the timer the damage tilt uses in place of {@code hurtTime}.
   */
  public int value(int hurtTime) {
    return holding ? held : hurtTime;
  }

  public void reset() {
    holding = false;
  }
}
