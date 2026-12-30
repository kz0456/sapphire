package dev.replay.engine.fake;

import dev.replay.api.CameraPose;
import dev.replay.api.FreeCamera;
import java.util.function.Supplier;

/**
 * A free camera without inertia.
 */
final class FakeFreeCamera implements FreeCamera {
  private final Supplier<CameraPose> shown;
  private CameraPose pose;
  private boolean on;
  private boolean collision;
  private float speed = 0.05F;
  private float startFov = 70;

  FakeFreeCamera(Supplier<CameraPose> shown, boolean collision) {
    this.shown = shown;
    this.collision = collision;
  }

  CameraPose pose() {
    return pose;
  }

  @Override
  public boolean on() {
    return on;
  }

  @Override
  public void on(boolean next) {
    if (next && !on) {
      pose = shown.get();
      startFov = pose.fov;
    }
    on = next;
  }

  @Override
  public void steer(double seconds, float mouseX, float mouseY, float forward, float right, float up, float roll, float zoom, boolean fast) {
    if (!on) return;
    double dt = Math.min(0.1, seconds) * (fast ? 2 : 1), step = blocksPerSecond() * dt;
    double length = Math.max(1, Math.hypot(forward, right)), yaw = Math.toRadians(pose.yaw);
    double f = forward / length * step, r = right / length * step;
    pose = new CameraPose(pose.x - Math.sin(yaw) * f - Math.cos(yaw) * r, pose.y + up * step * 0.7, pose.z + Math.cos(yaw) * f - Math.sin(yaw) * r,
        pose.yaw + mouseX * 0.15F, pose.pitch - mouseY * 0.15F, pose.roll + roll * 45 * (float) dt, pose.fov - zoom * 30 * (float) dt);
  }

  @Override
  public float speed() {
    return speed;
  }

  @Override
  public void speed(float setting) {
    speed = Math.max(0, Math.min(0.2F, setting));
  }

  @Override
  public double blocksPerSecond() {
    return speed * 0.98 / 0.09 * 20;
  }

  @Override
  public void pose(CameraPose next) {
    if (on && next != null) pose = next;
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
