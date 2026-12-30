package dev.sui.render;

import dev.sui.config.GlobalOptions;

/**
 * The "Dynamic FOV" setting, which works like OptiFine's.
 *
 * <p>While it is off, sprinting, flying, speed, slowness and drawing a bow do not change the FOV. The base FOV, zoom,
 * being underwater and the death view are not affected.
 */
public final class DynamicFov {
  private DynamicFov() {}

  /**
   * Returns the FOV multiplier the view moves towards each tick, including that of FOV Changer.
   *
   * <p>This is unchanged while Dynamic FOV is on and 1 while it is off, so the view settles at the player's FOV within a
   * few ticks.
   */
  public static float target(float multiplier) {
    return GlobalOptions.dynamicFov ? multiplier : 1.0F;
  }
}
