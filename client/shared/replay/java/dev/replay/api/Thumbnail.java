package dev.replay.api;

/**
 * A small picture.
 *
 * <p>The texture is only valid for the current frame, so this should be requested again on each frame.
 */
public final class Thumbnail extends Value {
  /**
   * Whether the picture is loaded. If not, a placeholder should be drawn.
   */
  public final boolean ready;
  public final int texture;
  public final int width;
  public final int height;

  /**
   * The part of the texture which is used. {@code v} runs downwards.
   */
  public final float u;
  public final float v;

  public Thumbnail(boolean ready, int texture, int width, int height, float u, float v) {
    this.ready = ready;
    this.texture = texture;
    this.width = width;
    this.height = height;
    this.u = u;
    this.v = v;
  }

  public static final Thumbnail NOT_READY = new Thumbnail(false, 0, 0, 0, 0, 0);

  @Override
  Object[] values() {
    return new Object[] {ready, texture, width, height, u, v};
  }
}
