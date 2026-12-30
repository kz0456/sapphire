package dev.replay.play;

import dev.replay.api.CameraPose;
import dev.replay.api.FreeCamera;
import java.util.function.Supplier;

/**
 * The free camera, which flies like a spectator in the same way at every frame rate.
 */
final class FlyCamera implements FreeCamera {
  /**
   * What the camera needs from the game.
   */
  interface Pilot {
    CameraPose shown();

    /**
     * Returns the mouse sensitivity setting, from 0 to 1.
     */
    float sensitivity();
    boolean invertMouse();
  }

  private static final double DRAG = -20 * Math.log(0.91), LIFT_DRAG = -20 * Math.log(0.6);
  private static final double RADIUS = 0.1;

  private final Pilot pilot;
  private final Supplier<Walls> walls;
  private final double[] velocity = new double[3];
  private CameraPose pose;
  private float startFov;
  private float speed = 0.05F;
  private boolean on, collision;

  FlyCamera(Pilot pilot, Supplier<Walls> walls, boolean collision) {
    this.pilot = pilot;
    this.walls = walls;
    this.collision = collision;
  }

  /**
   * Returns the current pose, or null if the camera is off.
   */
  CameraPose current() {
    return on ? pose : null;
  }

  @Override
  public boolean on() {
    return on;
  }

  @Override
  public void on(boolean next) {
    if (next == on) return;
    if (next) {
      pose = pilot.shown();
      if (pose == null) return;
      startFov = pose.fov;
    }
    stop();
    on = next;
  }

  private void stop() {
    velocity[0] = velocity[1] = velocity[2] = 0;
  }

  @Override
  public void steer(double seconds, float mouseX, float mouseY, float forward, float right, float up, float roll,
      float zoom, boolean fast) {
    if (!on) return;
    double time = seconds > 0 ? Math.min(0.1, seconds) : 0, boost = fast ? 2 : 1;
    double k = pilot.sensitivity() * 0.6 + 0.2, perPixel = 8 * k * k * k * 0.15;
    double yaw = pose.yaw + mouseX * perPixel;
    double pitch = pose.pitch - mouseY * perPixel * (pilot.invertMouse() ? -1 : 1);

    double length = Math.max(1, Math.hypot(forward, right)), top = blocksPerSecond() * boost / length;
    double sin = Math.sin(Math.toRadians(yaw)), cos = Math.cos(Math.toRadians(yaw));
    double[] way = {
      glide(0, (-forward * sin - right * cos) * top, DRAG, time),
      glide(1, Math.max(-1, Math.min(1, up)) * speed * 3 / 0.4 * 20 * boost, LIFT_DRAG, time),
      glide(2, (forward * cos - right * sin) * top, DRAG, time)};
    if (velocity[0] * velocity[0] + velocity[1] * velocity[1] + velocity[2] * velocity[2] < 1e-6) stop();

    double[] at = {pose.x, pose.y, pose.z};
    Walls solid = collision ? walls.get() : null;
    for (int axis : new int[] {1, 0, 2}) {
      double free = solid == null ? way[axis] : solid.move(at[0], at[1], at[2], RADIUS, axis, way[axis]);
      if (free != way[axis]) velocity[axis] = 0;
      at[axis] += free;
    }
    pose = new CameraPose(at[0], at[1], at[2], (float) yaw, (float) Math.max(-90, Math.min(90, pitch)),
        (float) (pose.roll + roll * 45 * boost * time), (float) (pose.fov - zoom * 30 * boost * time));
  }

  /**
   * Returns the distance covered in a time while the velocity approaches the goal.
   *
   * <p>This is exact, so the frame rate does not matter.
   */
  private double glide(int axis, double goal, double drag, double time) {
    double off = velocity[axis] - goal, left = Math.exp(-drag * time);
    velocity[axis] = goal + off * left;
    return goal * time + off * (1 - left) / drag;
  }

  @Override
  public float speed() {
    return speed;
  }

  @Override
  public void speed(float setting) {
    if (setting == setting) speed = Math.max(0, Math.min(0.2F, setting));
  }

  @Override
  public double blocksPerSecond() {
    return speed * 0.98 / 0.09 * 20;
  }

  @Override
  public void pose(CameraPose next) {
    if (!on || next == null) return;
    pose = next;
    stop();
  }

  @Override
  public void level() {
    if (on) pose = pose.withRoll(0).withFov(startFov);
  }

  @Override
  public boolean collision() {
    return collision;
  }

  @Override
  public void collision(boolean next) {
    collision = next;
  }
}
