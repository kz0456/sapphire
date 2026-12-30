package dev.sui.render;

/**
 * The distance test of the "Entity distance" setting.
 *
 * <p>Uses no game classes, so it can be checked separately.
 */
public final class EntityRange {
  /**
   * The highest value of the slider, from which nothing is limited.
   */
  public static final int OFF = 256;

  private EntityRange() {}

  /**
   * Whether a value of the setting limits anything.
   */
  public static boolean limited(int blocks) {
    return blocks > 0 && blocks < OFF;
  }

  /**
   * Whether an entity is beyond the setting.
   *
   * <p>The offsets are the position of the entity minus that of the camera. An entity at exactly the distance is still
   * drawn.
   */
  public static boolean tooFar(int blocks, double dx, double dy, double dz) {
    return limited(blocks) && dx * dx + dy * dy + dz * dz > (double) blocks * blocks;
  }
}
