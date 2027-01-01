package dev.replay.api;

/**
 * The place of a box of the HUD.
 */
public final class Spot extends Value {
  /**
   * The position in Sapphire's list of anchors.
   */
  public final int anchor;

  /**
   * The offset from the anchor in units of the HUD.
   */
  public final float x;
  public final float y;
  public final float scale;

  public Spot(int anchor, float x, float y, float scale) {
    this.anchor = Limits.clamp(anchor, 0, 10);
    this.x = Limits.clamp(x, -10_000, 10_000, 2);
    this.y = Limits.clamp(y, -10_000, 10_000, 2);
    this.scale = Limits.clamp(scale, 0.25F, 5, 2);
  }

  @Override
  Object[] values() {
    return new Object[] {anchor, x, y, scale};
  }
}
