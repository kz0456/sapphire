package dev.replay.api;

public interface FreeCamera {
  boolean on();

  /**
   * Turn the free camera on or off. It starts at the shown pose.
   */
  void on(boolean on);

  /**
   * Invoked by the UI on each frame while steering.
   *
   * <p>The mouse is in pixels. The axes, the roll and the zoom are from -1 to 1.
   */
  void steer(double seconds, float mouseX, float mouseY, float forward, float right, float up,
      float roll, float zoom, boolean fast);
  float speed();

  /**
   * Set the speed from 0 to 0.2. The default is 0.05.
   */
  void speed(float setting);
  double blocksPerSecond();
  void pose(CameraPose pose);

  /**
   * Reset the roll to 0 and the FOV to the one at the start.
   */
  void level();

  /**
   * Whether the camera collides with blocks.
   *
   * <p>Starts as {@link EngineSettings#freeCameraCollision}.
   */
  boolean collision();
  void collision(boolean on);
}
