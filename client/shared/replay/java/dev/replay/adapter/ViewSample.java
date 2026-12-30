package dev.replay.adapter;

/**
 * The camera of one frame.
 *
 * <p>Reused by its owner.
 */
public final class ViewSample {
  /**
   * Where the player looks.
   *
   * <p>The camera looks at {@code yaw + yawOffset} and {@code pitch + pitchOffset}, which are different in freelook.
   */
  public float yaw, pitch, yawOffset, pitchOffset;

  /**
   * The FOV of the world and of the hand with everything that changes them included, or 0 if unknown.
   */
  public float fov, handFov;

  /**
   * The distance in blocks between the eye and the camera behind it when nothing is in the way, or 0 if unknown.
   */
  public float orbit;

  /**
   * The share of the walking bob which was kept in the world and in the hand, or 0 if unknown.
   */
  public float bob, handBob;

  /**
   * Whether another mod hid the HUD, rather than F1.
   */
  public boolean hudHidden;
  public int perspective;
  public boolean cursor;

  /**
   * The position of the cursor from the middle of the GUI.
   */
  public float cursorX, cursorY;
  public int guiScale;

  public void copyFrom(ViewSample from) {
    yaw = from.yaw;
    pitch = from.pitch;
    yawOffset = from.yawOffset;
    pitchOffset = from.pitchOffset;
    fov = from.fov;
    handFov = from.handFov;
    orbit = from.orbit;
    bob = from.bob;
    handBob = from.handBob;
    hudHidden = from.hudHidden;
    perspective = from.perspective;
    cursor = from.cursor;
    cursorX = from.cursorX;
    cursorY = from.cursorY;
    guiScale = from.guiScale;
  }
}
