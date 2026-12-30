package dev.replay.api;

/**
 * Where a camera is and where it looks. {@code x}, {@code y} and {@code z} are the position of the eye.
 */
public final class CameraPose extends Value {
  static final CameraPose ORIGIN = new CameraPose(0, 0, 0, 0, 0, 0, 70);

  public final double x;
  public final double y;
  public final double z;

  /**
   * The yaw in degrees, which can be more than a full turn.
   */
  public final float yaw;

  /**
   * The pitch from -90 to 90 degrees.
   */
  public final float pitch;

  /**
   * The yaw in degrees, which can be more than a full turn.
   */
  public final float roll;

  /**
   * The vertical field of view from 5 to 150 degrees.
   */
  public final float fov;

  public CameraPose(double x, double y, double z, float yaw, float pitch, float roll, float fov) {
    this.x = Limits.coordinate(x);
    this.y = Limits.coordinate(y);
    this.z = Limits.coordinate(z);
    this.yaw = Limits.finite(yaw);
    this.pitch = Limits.clamp(pitch, -90, 90, 0);
    this.roll = Limits.finite(roll);
    this.fov = Limits.clamp(fov, 5, 150, 70);
  }

  public CameraPose withX(double x) {
    return new CameraPose(x, y, z, yaw, pitch, roll, fov);
  }

  public CameraPose withY(double y) {
    return new CameraPose(x, y, z, yaw, pitch, roll, fov);
  }

  public CameraPose withZ(double z) {
    return new CameraPose(x, y, z, yaw, pitch, roll, fov);
  }

  public CameraPose withYaw(float yaw) {
    return new CameraPose(x, y, z, yaw, pitch, roll, fov);
  }

  public CameraPose withPitch(float pitch) {
    return new CameraPose(x, y, z, yaw, pitch, roll, fov);
  }

  public CameraPose withRoll(float roll) {
    return new CameraPose(x, y, z, yaw, pitch, roll, fov);
  }

  public CameraPose withFov(float fov) {
    return new CameraPose(x, y, z, yaw, pitch, roll, fov);
  }

  @Override
  Object[] values() {
    return new Object[] {x, y, z, yaw, pitch, roll, fov};
  }
}
