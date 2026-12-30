package dev.replay.play;

/**
 * The blocks which stop the free camera.
 */
interface Walls {
  /**
   * Returns how far a box may move along an axis before it hits a block, between 0 and {@code distance}.
   *
   * @param radius The size of the box around the point.
   * @param axis 0 for x, 1 for y or 2 for z.
   */
  double move(double x, double y, double z, double radius, int axis, double distance);
}
