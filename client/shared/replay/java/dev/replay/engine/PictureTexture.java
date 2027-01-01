package dev.replay.engine;

import net.minecraft.client.renderer.texture.DynamicTexture;

/**
 * An OpenGL texture filled from pixels in memory, for thumbnails and test pictures.
 *
 * <p>Must be used from the client thread.
 */
public final class PictureTexture {
  public final int width;
  public final int height;
  private final DynamicTexture texture;

  public PictureTexture(int width, int height) {
    this.width = width;
    this.height = height;
    texture = new DynamicTexture(width, height);
  }

  /**
   * Set the pixels as ARGB with the top row first.
   */
  public void set(int[] argb) {
    System.arraycopy(argb, 0, texture.getTextureData(), 0, width * height);
    texture.updateDynamicTexture();
  }

  /**
   * Returns the pixels, which must not be changed.
   */
  public int[] pixels() {
    return texture.getTextureData();
  }

  public int id() {
    return texture.getGlTextureId();
  }

  public void free() {
    texture.deleteGlTexture();
  }
}
