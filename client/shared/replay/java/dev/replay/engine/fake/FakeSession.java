package dev.replay.engine.fake;

import dev.replay.api.CameraKey;
import dev.replay.api.CameraPose;
import dev.replay.api.Clip;
import dev.replay.api.ExportSettings;
import dev.replay.api.FreeCamera;
import dev.replay.api.PlayerSession;
import dev.replay.api.Project;
import dev.replay.api.ReplayError;
import dev.replay.api.SceneFrame;
import dev.replay.api.Span;
import dev.replay.api.TitlePainter;
import dev.replay.api.ViewOptions;
import dev.replay.engine.EngineContext;
import java.util.Collections;
import java.util.List;

/**
 * A session with a playhead that moves by itself and seeks that take a moment.
 *
 * <p>Titles are not painted, as the painter belongs to the UI. The UI can call it itself while it runs on made-up data.
 */
final class FakeSession implements PlayerSession {
  private final EngineContext context;
  private final Runnable closed;
  private final FakeScene scene = new FakeScene();
  private final FakeFreeCamera camera;
  private Project project;
  private double time;
  private double last = Fake.seconds();
  private double seekStart, seekEnd;
  private boolean playing;
  private boolean muted;
  private double rate = 1;
  private Span loop;
  private ViewOptions view = ViewOptions.defaults();
  private Object drawn;

  FakeSession(EngineContext context, Project project, double time, Runnable closed) {
    this.context = context;
    this.project = project;
    this.closed = closed;
    camera = new FakeFreeCamera(this::shownPose, context.settings().freeCameraCollision);
    seek(time);
  }

  /**
   * Move the playhead by the time since the last call.
   */
  private void update() {
    double now = Fake.seconds(), passed = now - last;
    last = now;
    if (!playing || now < seekEnd) return;
    time += passed * 20 * rate;
    double from = loop == null ? 0 : loop.start, to = loop == null ? duration() : Math.min(duration(), loop.end);
    if (time >= from && time < to) return;
    if (loop != null && to > from) {
      time = rate > 0 ? from : to - 0.01;
    } else {
      time = Math.max(0, Math.min(duration(), time));
      playing = false;
    }
  }

  @Override
  public Project project() {
    return project;
  }

  @Override
  public void project(Project next) {
    update();
    project = next;
    time = Math.min(time, duration());
    drawn = null;
  }

  @Override
  public double time() {
    update();
    return time;
  }

  @Override
  public int duration() {
    return project.duration();
  }

  @Override
  public int clipIndex() {
    return project.clipIndexAt((int) time());
  }

  @Override
  public int sourceTick() {
    int clip = clipIndex();
    return clip < 0 ? 0 : project.sourceTick(clip, time);
  }

  @Override
  public void seek(double timelineTick) {
    update();
    double target = Math.max(0, Math.min(duration(), timelineTick));
    seekStart = Fake.seconds();
    seekEnd = seekStart + Math.min(0.9, 0.08 + Math.abs(target - time) / 2000);
    time = target;
  }

  @Override
  public void scrub(double timelineTick) {
    update();
    time = Math.max(0, Math.min(duration(), timelineTick));
    seekStart = Fake.seconds();
    seekEnd = seekStart + 0.1;
  }

  @Override
  public boolean settled() {
    return Fake.seconds() >= seekEnd;
  }

  @Override
  public boolean loadingPacks() {
    return false;
  }

  @Override
  public boolean loadsPacksOnClose() {
    return false;
  }

  @Override
  public double seekProgress() {
    return settled() ? 1 : (Fake.seconds() - seekStart) / (seekEnd - seekStart);
  }

  @Override
  public boolean playing() {
    update();
    return playing;
  }

  @Override
  public void play() {
    update();
    if (time >= duration() && rate > 0) time = loop == null ? 0 : loop.start;
    playing = duration() > 0;
  }

  @Override
  public void pause() {
    update();
    playing = false;
  }

  @Override
  public double rate() {
    return rate;
  }

  @Override
  public void rate(double next) {
    update();
    if (next != 0 && next == next) rate = Math.max(-8, Math.min(8, next));
  }

  @Override
  public void loop(Span span) {
    loop = span;
  }

  @Override
  public ViewOptions view() {
    return view;
  }

  @Override
  public void view(ViewOptions next) {
    view = next;
  }

  @Override
  public void style(ExportSettings next) {}

  @Override
  public void frameSize(int width, int height) {
    if (scene.size(width, height)) drawn = null;
  }

  @Override
  public SceneFrame frame() {
    update();
    if (!settled() && scene.last().texture != 0) return scene.last();
    CameraPose pose = shownPose();
    // update at most 60 times a second
    Object now = java.util.Arrays.asList(Math.floor(time * 3), pose, view);
    if (now.equals(drawn)) return scene.last();
    drawn = now;
    return scene.draw(project, time, pose, camera.on() ? "free camera" : "hud " + (view.hud ? "on" : "off"));
  }

  @Override
  public void titlePainter(TitlePainter painter) {}

  @Override
  public boolean muted() {
    return muted;
  }

  @Override
  public void muted(boolean next) {
    muted = next;
  }

  @Override
  public FreeCamera freeCamera() {
    return camera;
  }

  @Override
  public CameraPose shownPose() {
    if (camera.on()) return camera.pose();
    int clip = project.clipIndexAt((int) time);
    if (clip < 0) return FakePicture.player(0);
    CameraPose path = pathPose(clip, FakeScene.sourceTime(project, clip, time));
    return path == null ? playerPose() : path;
  }

  @Override
  public CameraPose playerPose() {
    return FakePicture.player(FakeScene.sourceTime(project, project.clipIndexAt((int) time), time));
  }

  @Override
  public CameraPose pathPose(int clipIndex, double sourceTick) {
    return pose(project, clipIndex, sourceTick);
  }

  static CameraPose pose(Project project, int clipIndex, double tick) {
    Clip clip = project.clips.get(clipIndex);
    CameraKey before = null, after = null;
    for (CameraKey key : clip.keys) {
      if (key.tick < clip.start || key.tick >= clip.end) continue;
      if (key.tick <= tick) before = key;
      else if (after == null) after = key;
    }
    if (before == null) before = after;
    if (after == null) after = before;
    if (before == null || before.playerView) return null;
    if (after.playerView || before == after || before.easing == CameraKey.Easing.CUT) return before.pose;
    double t = (tick - before.tick) / (after.tick - before.tick);
    CameraPose a = before.pose, b = after.pose;
    double turn = Math.IEEEremainder(b.yaw - a.yaw, 360);
    return new CameraPose(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t, a.z + (b.z - a.z) * t, (float) (a.yaw + turn * t),
        (float) (a.pitch + (b.pitch - a.pitch) * t), (float) (a.roll + (b.roll - a.roll) * t), (float) (a.fov + (b.fov - a.fov) * t));
  }

  @Override
  public List<ReplayError> problems() {
    return Collections.emptyList();
  }

  @Override
  public void close(Runnable after) {
    playing = false;
    scene.release();
    closed.run();
    context.events().sessionClosed(null);
    if (after != null) context.post(after);
  }
}
