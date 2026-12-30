package dev.replay.api;

public final class SceneFrame extends Value {
  /**
   * The id of the texture, or 0 if there is no picture yet.
   */
  public final int texture;
  public final int width;
  public final int height;

  /**
   * The part of the texture which is used. {@code v} runs upwards as in OpenGL.
   */
  public final float u;
  public final float v;

  /**
   * Increases with every new picture.
   */
  public final long serial;

  public SceneFrame(int texture, int width, int height, float u, float v, long serial) {
    this.texture = texture;
    this.width = width;
    this.height = height;
    this.u = u;
    this.v = v;
    this.serial = serial;
  }

  public static final SceneFrame NONE = new SceneFrame(0, 0, 0, 0, 0, 0);

  @Override
  Object[] values() {
    return new Object[] {texture, width, height, u, v, serial};
  }
}
