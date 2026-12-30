package dev.sui.sapphire;

import java.nio.FloatBuffer;
import org.lwjgl.BufferUtils;

/**
 * How the player model in the menu stands, including the lens it is seen through and its walk.
 */
final class Pose {
  /**
   * The distance of the camera from the player in blocks.
   */
  private static final float DISTANCE = 6;
  private static final FloatBuffer LENS = BufferUtils.createFloatBuffer(16);
  static {
    LENS.put(new float[] {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, -1 / DISTANCE, 0, 0, 0, 1});
    LENS.flip();
  }

  /**
   * How far the arms and legs swing, in radians.
   */
  static final float ARMS = 0.42F, LEGS = 0.5F;

  private Pose() {}

  /**
   * Returns a lens which draws nearer parts larger, although menus have no perspective.
   */
  static FloatBuffer lens() {
    LENS.rewind();
    return LENS;
  }

  /**
   * Returns the GUI units per block at which the whole player fits the box at a zoom of 1.
   */
  static float size(float w, float h, float zoom) {
    return Math.min(h * 0.4F, w * 0.6F) * zoom;
  }

  /**
   * Returns the angle of the cape.
   *
   * @param step The step of the walk, or NaN while standing still.
   */
  static float cape(float step) {
    return Float.isNaN(step) ? 7 : 17 + 2.5F * (float) Math.sin(step * 2);
  }
}
