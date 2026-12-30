package dev.replay.record;

import dev.replay.adapter.ViewSample;
import dev.replay.format.ByteWriter;
import dev.replay.format.EntryCodec;
import dev.replay.format.LogType;
import net.minecraft.client.Minecraft;

/**
 * Records the camera and cursor many times per tick.
 *
 * <p>Must be called on the client thread.
 */
final class ViewLog {
  private static final float ANGLE = 0.01F, POINT = 0.05F, LENGTH = 0.005F;

  /**
   * The walking bob below which nothing can be said about the share of it that is kept.
   */
  private static final float NO_BOB = 1e-4F;

  private final Recorder recorder;

  /**
   * The yaw, pitch, yaw offset, pitch offset, FOV, hand FOV, distance behind the player, bob and hand bob.
   */
  private final SampleLine angles = new SampleLine(ANGLE, ANGLE, ANGLE, ANGLE, ANGLE, ANGLE, LENGTH, ANGLE, ANGLE);
  private final SampleLine points = new SampleLine(POINT, POINT);
  private final float[] values = new float[9], point = new float[2];
  private final ViewSample now = new ViewSample(), out = new ViewSample();
  private ViewSample written = new ViewSample();
  private boolean whole = true, pointed, hudHidden;

  /**
   * Whether a camera was seen since {@code clear}.
   */
  private boolean placed;

  /**
   * Whether the world of this frame was drawn, which means the hand comes next.
   */
  private boolean hand;

  /**
   * The number of samples written since the last tick.
   */
  private int inTick;
  private int perspective, guiScale;
  private long due;
  private float yaw, pitch, yawOffset, pitchOffset;

  /**
   * What the frames use, or 0 if not seen yet.
   *
   * <p>The settings are never used here, as they know nothing of zoom, sprinting or speed.
   */
  private float fov, handFov, orbit, bob, handBob;
  private float ownBob;
  private boolean hudWanted, hudDrawn, noHud;

  ViewLog(Recorder recorder) {
    this.recorder = recorder;
  }

  void clear() {
    angles.clear();
    points.clear();
    whole = true;
    pointed = false;
    inTick = 0;
    placed = noHud = hudWanted = false;
    fov = handFov = orbit = bob = handBob = yawOffset = pitchOffset = 0;
  }

  /**
   * Make the next entries complete, as a keyframe comes before them.
   */
  void whole() {
    whole = true;
    angles.whole();
    points.whole();
  }

  /**
   * Returns what the camera is according to the log.
   */
  ViewSample last() {
    ViewSample copy = new ViewSample();
    copy.copyFrom(written);
    return copy;
  }

  /**
   * Invoked when a frame begins.
   *
   * <p>Reads where the player looks before anything lends them another direction for the camera.
   */
  void frame(float partial) {
    recorder.capture().view(now, partial);
    yaw = now.yaw;
    pitch = now.pitch;
    Minecraft mc = Minecraft.getMinecraft();
    ownBob = mc.thePlayer == null ? 0 : mc.thePlayer.cameraYaw;
    // the last frame should have had a HUD but had none, because the cinematic zoom hides it
    noHud = hudWanted && !hudDrawn;
    hudWanted = !mc.gameSettings.hideGUI && mc.currentScreen == null;
    hudDrawn = false;
    hand = false;
  }

  void fov(float used) {
    fov = used;
  }

  void handFov(float used) {
    handFov = used;
  }

  /**
   * Invoked when the walking bob is about to be drawn.
   *
   * @param used The share of it that is drawn.
   */
  void bob(float used) {
    if (!(Math.abs(ownBob) > NO_BOB)) return;
    if (hand) handBob = used / ownBob;
    else bob = used / ownBob;
  }

  void hud() {
    hudDrawn = true;
  }

  boolean due() {
    return System.nanoTime() >= due;
  }

  /**
   * Invoked when the camera is being placed.
   *
   * @param distance How far it is behind the player if it is not in their head.
   */
  void camera(float partial, float distance) {
    hand = placed = true;
    // 0 would mean unknown
    orbit = Math.max(0.01F, distance);
    long time = System.nanoTime(), step = 1_000_000_000L / recorder.settings().samplesPerSecond;
    if (time < due) return;
    due = Math.max(due + step, time - step);
    if (recorder.busy()) return;
    recorder.capture().view(now, partial);
    float cameraYaw = now.yaw, cameraPitch = now.pitch;
    now.yaw = yaw;
    now.pitch = pitch;
    now.yawOffset = yawOffset = cameraYaw - yaw;
    now.pitchOffset = pitchOffset = cameraPitch - pitch;
    used();
    sample(recorder.sub());
  }

  private void used() {
    if (fov > 0) now.fov = fov;
    now.handFov = handFov;
    now.orbit = orbit;
    now.bob = bob;
    now.handBob = handBob;
    now.hudHidden = noHud;
  }

  /**
   * Write the last sample of a tick, and at least one per tick.
   */
  void endOfTick() {
    int sub = recorder.sub();
    if (inTick == 0 && angles.lastAt() < recorder.tick()) {
      recorder.capture().view(now, 1);
      now.yawOffset = yawOffset;
      now.pitchOffset = pitchOffset;
      // a view chosen in this tick is written with its first frame, as its offsets are not known yet
      if (placed) now.perspective = perspective;
      used();
      sample(sub);
    }
    if (angles.finish()) angles(angles.keptAt, angles.kept, perspective);
    if (points.finish()) point(points.keptAt, points.kept);
    inTick = 0;
  }

  private void sample(int sub) {
    double at = recorder.tick() + sub / 1000.0;
    values[0] = now.yaw;
    values[1] = now.pitch;
    values[2] = now.yawOffset;
    values[3] = now.pitchOffset;
    values[4] = now.fov;
    values[5] = now.handFov;
    values[6] = now.orbit;
    values[7] = now.bob;
    values[8] = now.handBob;
    if (whole || now.perspective != perspective || now.hudHidden != hudHidden) {
      if (angles.finish()) angles(angles.keptAt, angles.kept, perspective);
      perspective = now.perspective;
      hudHidden = now.hudHidden;
      angles.whole();
    }
    int found = angles.offer(at, values);
    if (found == SampleLine.WRITE_KEPT_FIRST) angles(angles.keptAt, angles.kept, perspective);
    if (found != SampleLine.LEFT_OUT) angles(at, values, perspective);
    if (!now.cursor) {
      if (points.finish()) point(points.keptAt, points.kept);
      points.clear();
      pointed = false;
      return;
    }
    point[0] = now.cursorX;
    point[1] = now.cursorY;
    if (!pointed || now.guiScale != guiScale) {
      points.whole();
      pointed = true;
      guiScale = now.guiScale;
    }
    found = points.offer(at, point);
    if (found == SampleLine.WRITE_KEPT_FIRST) point(points.keptAt, points.kept);
    if (found != SampleLine.LEFT_OUT) point(at, point);
  }

  private int sub(double at) {
    return Math.max(0, Math.min(999, (int) Math.round((at - recorder.tick()) * 1000)));
  }

  private void angles(double at, float[] v, int perspective) {
    out.yaw = v[0];
    out.pitch = v[1];
    out.yawOffset = v[2];
    out.pitchOffset = v[3];
    out.fov = v[4];
    out.handFov = v[5];
    out.orbit = v[6];
    out.bob = v[7];
    out.handBob = v[8];
    out.hudHidden = hudHidden;
    out.perspective = perspective;
    ByteWriter entry = recorder.entry().u16(sub(at));
    EntryCodec.writeView(entry, whole ? null : written, out);
    recorder.write(LogType.VIEW);
    whole = false;
    inTick++;
    written.copyFrom(out);
    written.cursor = pointed;
    written.cursorX = point[0];
    written.cursorY = point[1];
    written.guiScale = guiScale;
  }

  private void point(double at, float[] v) {
    recorder.entry().u16(sub(at)).f32(v[0]).f32(v[1]).u8(guiScale);
    recorder.write(LogType.CURSOR);
    written.cursor = true;
    written.cursorX = v[0];
    written.cursorY = v[1];
    written.guiScale = guiScale;
  }
}
