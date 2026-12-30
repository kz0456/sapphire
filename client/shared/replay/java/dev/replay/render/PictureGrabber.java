package dev.replay.render;

import java.util.function.Consumer;

/**
 * Copies the picture of the live game at a small size, for thumbnails while recording.
 *
 * <p>Must be called on the client thread.
 */
public interface PictureGrabber {
  /**
   * Copy the picture.
   *
   * @param pixels Receives the BGRA pixels with the top row first, a few frames later on the client thread.
   * @return False if it is busy and should be tried again later.
   */
  boolean grab(int width, int height, Consumer<byte[]> pixels);
}
