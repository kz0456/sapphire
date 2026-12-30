package dev.replay.api;

/**
 * A place the camera passes at a source tick.
 *
 * <p>There is at most one per tick and clip.
 */
public final class CameraKey extends Value {
  public enum Easing { LINEAR, IN, OUT, IN_OUT, CUT }

  /**
   * The tick in the source recording.
   */
  public final int tick;

  /**
   * The pose to use. Ignored if {@link #playerView} is set.
   */
  public final CameraPose pose;

  /**
   * Whether the recorded player's view is used from here on.
   */
  public final boolean playerView;

  /**
   * The easing towards the next key.
   */
  public final Easing easing;

  public CameraKey(int tick, CameraPose pose, boolean playerView, Easing easing) {
    this.tick = tick;
    this.pose = pose == null ? CameraPose.ORIGIN : pose;
    this.playerView = playerView;
    this.easing = easing == null ? Easing.LINEAR : easing;
  }

  public CameraKey withTick(int tick) {
    return new CameraKey(tick, pose, playerView, easing);
  }

  public CameraKey withPose(CameraPose pose) {
    return new CameraKey(tick, pose, playerView, easing);
  }

  public CameraKey withPlayerView(boolean playerView) {
    return new CameraKey(tick, pose, playerView, easing);
  }

  public CameraKey withEasing(Easing easing) {
    return new CameraKey(tick, pose, playerView, easing);
  }

  @Override
  Object[] values() {
    return new Object[] {tick, pose, playerView, easing};
  }
}
