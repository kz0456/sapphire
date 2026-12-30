package dev.sui.gui;

/**
 * A screen that knows how many frames per second it needs.
 */
public interface PacedScreen {
  /**
   * Returns the frame rate limit, where 0 is the normal limit.
   */
  int framesPerSecond();

  /**
   * Whether it works through frames as fast as possible, even behind other windows. This is the case for a video
   * export.
   */
  boolean working();
}
