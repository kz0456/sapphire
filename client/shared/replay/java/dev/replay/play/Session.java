package dev.replay.play;

import dev.replay.adapter.Adapters;
import dev.replay.adapter.RenderAdapter;
import dev.replay.adapter.SavedView;
import dev.replay.adapter.ViewSample;
import dev.replay.api.CameraPose;
import dev.replay.api.Clip;
import dev.replay.api.Edits;
import dev.replay.api.ExportSettings;
import dev.replay.api.FreeCamera;
import dev.replay.api.PlayerSession;
import dev.replay.api.Project;
import dev.replay.api.ReplayError;
import dev.replay.api.SceneFrame;
import dev.replay.api.SoundGroup;
import dev.replay.api.SourceId;
import dev.replay.api.Span;
import dev.replay.api.TitlePainter;
import dev.replay.api.ViewOptions;
import dev.replay.engine.EngineContext;
import dev.replay.engine.EngineImpl;
import dev.replay.format.ReplayFile;
import dev.replay.format.Storage;
import dev.replay.render.ScenePainter;
import dev.replay.sound.SoundRecorder;
import dev.replay.sound.VoicePlayer;
import dev.sapphire.replay.ReplayMods;
import dev.sapphire.replay.ReplayState;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.shader.Framebuffer;

/**
 * An open project, which consists of the playhead, the replay world under it and its picture.
 *
 * <p>Must be called on the client thread.
 */
final class Session implements PlayerSession, FrameSource {
  private static final long PLAY_BUDGET = 12_000_000, SEEK_BUDGET = 40_000_000, TERRAIN_BUDGET = 25_000_000;

  /**
   * The limits for playing backwards, which is a chain of jumps.
   *
   * <p>These are the most pictures per second and the fewest ticks between them.
   */
  private static final double BACK_PICTURES = 10, BACK_TICKS = 5;
  private static final double SKIN_WAIT = 4;

  /**
   * The number of ticks before the playhead whose camera is kept for motion blur.
   */
  private static final double TRAIL = 4;

  private final Minecraft mc = Minecraft.getMinecraft();
  private final EngineContext context;
  private final Game game;
  private final Packs packs;
  private final Sources sources;
  private final Problems problems = new Problems();
  private final FlyCamera camera;
  private final FrozenTimer timer = new FrozenTimer();
  private final SavedGame saved;

  private Project project;

  /**
   * The position of the playhead on the timeline.
   */
  private double time;

  /**
   * How far playing backwards has got.
   */
  private double backTime;

  /**
   * The newest target while scrubbing.
   */
  private double queued = -1;
  private boolean scrubbing;
  private boolean playing, settled, begun;
  private double rate = 1;
  private Span loop;
  private ViewOptions view = ViewOptions.defaults();

  /**
   * The look of the video, or null for plain colors without blur.
   */
  private ExportSettings style;
  private TitlePainter titles;
  private int width = 854, height = 480;

  private Stage stage;

  private Object world;
  private double partial;

  /**
   * The camera, or null for the player's view.
   */
  private CameraPose pose;
  private CameraPath[] paths = {};
  private long lastLoop = System.nanoTime(), lastBack, waitStart;
  private static final int TOLD = 1, LOADED = 2;

  /**
   * The step of loading packs.
   *
   * <p>The viewer is told first, because the game stands still afterwards.
   */
  private int packsStep;
  private boolean soundPaused;

  /**
   * Whether somebody looks at the picture.
   */
  private boolean asked;
  private List<Object> drawn;
  private double drawnTime;
  private int drawnClip;

  /**
   * Whether there was no jump since the last picture.
   */
  private boolean unbroken;
  private SceneFrame frame = SceneFrame.NONE;
  private Framebuffer scratch;
  private int screenless;

  private boolean closing, closed;
  private Runnable after;
  private ReplayError reason;

  /**
   * Called instead of moving the preview during an export.
   */
  private Runnable export;
  private Project keptProject;
  private double keptTime;
  private int exportClip, exportTick;

  private boolean restart;

  Session(EngineContext context, Game game, Packs packs, Sources sources, Project project, double time) {
    this.context = context;
    this.game = game;
    this.packs = packs;
    this.sources = sources;
    this.project = project;
    this.time = inside(time);
    FlyCamera.Pilot pilot = new FlyCamera.Pilot() {
      @Override public CameraPose shown() { return shownPose(); }
      @Override public float sensitivity() { return mc.gameSettings.mouseSensitivity; }
      @Override public boolean invertMouse() { return mc.gameSettings.invertMouse; }
    };
    camera = new FlyCamera(pilot, () -> game.worldReady() ? game : null, context.settings().freeCameraCollision);
    game.problems(problems);
    ReplayState.clockNanos = Math.max(ReplayState.clockNanos, System.currentTimeMillis() * 1_000_000L);
    PlayHooks.clockOffset = Minecraft.getSystemTime() - ReplayState.clockNanos / 1_000_000L;
    ReplayMods.clear();
    ReplayState.active = true;
    ReplayState.generation++;
    PlayHooks.session = this;
    PlayHooks.voice = this::voice;
    SavedGame kept = null;
    try {
      kept = new SavedGame(mc, game, timer);
    } finally {
      if (kept == null) {
        ReplayState.active = false;
        PlayHooks.session = null;
      }
    }
    saved = kept;
    PlayHooks.opened();
    for (Clip clip : project.clips)
      if (clip.packs != null) {
        packs.refresh();
        break;
      }
    seek(time);
  }

  Game game() {
    return game;
  }

  /**
   * Whether something could be shown, or nothing ever will be.
   */
  boolean begun() {
    return begun;
  }

  ReplayError reason() {
    return reason;
  }

  boolean closed() {
    return closed;
  }

  void loop() {
    long now = System.nanoTime();
    double seconds = Math.min(0.25, (now - lastLoop) / 1e9);
    lastLoop = now;
    try {
      if (mc.theWorld != world) {
        // something else left our world, for example to join a server. only clean up behind it
        world = null;
        after = null;
        leave(false);
        return;
      }
      if (closing) {
        leave(true);
        return;
      }
      if (export != null) {
        // the scene begins and ends in it, with the replay's own screen
        export.run();
        return;
      }
      if (mc.currentScreen == null && ++screenless > 40) {
        // nobody is left to end it
        close(null);
        return;
      }
      if (mc.currentScreen != null) screenless = 0;
      advance(seconds, now);
      move();
      picture();
    } catch (Throwable t) {
      EngineImpl.LOG.error("The replay stopped", t);
      fail(ReplayError.of(ReplayError.Code.INTERNAL, t));
    } finally {
      ReplayState.scene = false;
      PlayHooks.hurry = !closed && !settled;
      mc.getFramebuffer().bindFramebuffer(true);
    }
  }

  /**
   * Close the files.
   *
   * <p>Nothing else matters when the game ends.
   */
  void shutdown() {
    closed = true;
    step("threads", this::dropStage);
    step("files", sources::close);
  }

  void fail(ReplayError why) {
    if (reason == null) reason = why;
    closing = true;
    leave(true);
  }

  /**
   * Move the playhead by the time that passed.
   */
  private void advance(double seconds, long now) {
    if (settled && queued >= 0) {
      double next = queued;
      queued = -1;
      go(next, false);
    }
    if (!playing || !settled) return;
    double from = loop == null ? 0 : Math.max(0, loop.start), to = loop == null ? duration() : Math.min(duration(), loop.end);
    if (rate < 0) {
      backTime = Math.max(backTime + seconds * 20 * rate, time + 20 * rate);
      if (now - lastBack < 1e9 / BACK_PICTURES || time - backTime < BACK_TICKS && backTime > from) return;
      lastBack = now;
      double next = Math.max(from, backTime);
      if (time <= from) {
        if (loop == null || to <= from) {
          playing = false;
          return;
        }
        next = to - 0.01;
      }
      go(next, false);
      return;
    }
    double next = time + seconds * 20 * rate;
    if (loop != null && to > from && next >= to) {
      go(from, false);
      return;
    }
    if (next >= duration()) {
      next = duration();
      playing = false;
    }
    time = next;
  }

  /**
   * Bring the world to the playhead.
   */
  private void move() {
    int clip = clipIndex();
    if (clip < 0) {
      stage = null;
      PlayScene.clip = null;
      settled = true;
      return;
    }
    double source = sourceTime(clip, time);
    boolean seeking = !settled;
    if (!aim(clip, source)) {
      settled = false;
      return;
    }
    if (stage == null) {
      settled = true;
      return;
    }
    int tick = (int) source;
    if (!seeking && !stage.arrived() && (stage.jumping() || tick - stage.tick() > 40)) {
      // the next clip, or a gap in the file
      settled = false;
      seeking = true;
      waitStart = 0;
    }
    stage.seeking = seeking;
    stage.backwards = playing && rate < 0;
    if (!work(clip, source, settled ? PLAY_BUDGET : SEEK_BUDGET)) return;
    if (stage.arrived()) {
      if (!settled) settle();
    } else if (settled) {
      // too slow for this speed, so the playhead waits for the world
      time = Math.min(time, project.timelineTick(clip, stage.tick() + 1));
    }
  }

  /**
   * Work towards a moment.
   *
   * @return False if the file turned out to be unusable.
   */
  private boolean work(int clip, double source, long budget) {
    try {
      PlayHooks.inScene(() -> {
        stage.work(System.nanoTime() + budget);
        if (stage.loaded()) prepare(clip, stage.arrived() ? source - stage.tick() : 1);
        return null;
      });
      return true;
    } catch (Stage.Unplayable e) {
      SourceId id = project.clips.get(clip).source;
      EngineImpl.LOG.warn("{} has no state that can be loaded", id);
      dropStage();
      sources.refuse(id, new ReplayError(ReplayError.Code.FILE_DAMAGED, "No state can be loaded", 0));
      ReplayError nothing = sources.nothing();
      if (nothing != null) fail(nothing);
      return false;
    } finally {
      if (!closed) world = mc.theWorld;
    }
  }

  /**
   * Choose the file and the tick.
   *
   * @return False while the file is still being read.
   */
  private boolean aim(int index, double source) {
    Clip clip = project.clips.get(index);
    PlayScene.clip = clip;
    ReplayFile file = sources.file(clip.source);
    if (file == null) {
      if (sources.loading(clip.source)) return false;
      if (stage != null || mc.theWorld != null) {
        dropStage();
        game.leaveWorld();
        world = null;
      }
      ReplayError error = sources.error(clip.source);
      problems.add(error == null ? ReplayError.Code.FILE_MISSING : error.code, clip.source.value, null);
      return true;
    }
    if (!packs(clip)) return false;
    if (stage == null || stage.file() != file) {
      dropStage();
      Storage storage = context.find(Storage.class);
      stage = new Stage(game, file, new Checkpoints(file, storage.chunkCopy(), context.settings().checkpointMegabytes, problems),
          this::outbound, problems);
      settled = false;
      waitStart = 0;
    }
    stage.tickNanos = 50_000_000L * clip.speed.den / clip.speed.num;
    stage.target((int) source);
    return true;
  }

  /**
   * Load the resource packs of the clip.
   *
   * @return False while they are not loaded.
   */
  private boolean packs(Clip clip) {
    if (packs.fit(clip.packs)) {
      if (packsStep == TOLD) packsStep = 0;
      return true;
    }
    boolean preview = export == null && begun;
    // go to the place first, and load its packs when the playhead rests
    if (preview && scrubbing) return true;
    if (preview && packsStep == 0) {
      packsStep = TOLD;
      // draw one picture which says what is happening
      return false;
    }
    packsStep = LOADED;
    settled = unbroken = false;
    waitStart = 0;
    if (Adapters.sound != null) Adapters.sound.stopAll();
    packs.load(clip.packs, problems);
    if (mc.theWorld != null) game.clearEffects();
    lastLoop = System.nanoTime();
    return packs.fit(clip.packs);
  }

  private void dropStage() {
    if (stage != null) stage.close();
    stage = null;
  }

  private void outbound(Object packet) {
    // a replay sends nothing
  }

  /**
   * Prepare the player, camera and clock for the moment that is drawn next.
   *
   * <p>Must be called in the scene.
   */
  private void prepare(int clip, double part) {
    partial = Math.max(0, Math.min(1, part));
    stage.feed(partial);
    stage.clock(partial);
    stage.track().forget(stage.tick() - TRAIL);
    Integer day = project.clips.get(clip).timeOfDay;
    game.timeOfDay(day == null ? -1 : day);
    ReplayState.clipTime = day != null;
    look(clip, partial);
    PlayHooks.ownListener = pose != null && Adapters.sound != null;
    if (PlayHooks.ownListener) Adapters.sound.listener(pose);
  }

  /**
   * Set the camera to a position on the way to the next tick, or before the last tick if below 0.
   *
   * <p>Everything that moves by ticks stays at the last tick then.
   */
  private void look(int clip, double part) {
    double at = stage.tick() + part;
    partial = Math.max(0, part);
    timer.renderPartialTicks = (float) partial;
    if (stage.track().at(at, PlayScene.view)) {
      PlayScene.view.cursor = stage.pointerShown();
      game.look(PlayScene.view);
    }
    CameraPose flown = export == null ? camera.current() : null;
    pose = flown != null ? flown : path(clip).at(at, playerPose());
  }

  /**
   * The moments around the playhead, for the picture of the preview.
   */
  private final class Here implements ScenePainter.Moments {
    private final int clip = clipIndex();
    private final double part = partial;
    private double now;

    @Override
    public void back(double ticks) {
      if (stage == null || ticks == now) return;
      now = ticks;
      look(clip, part - ticks);
    }

    @Override public float partial() { return (float) partial; }
    @Override public CameraPose pose() { return stage == null ? null : pose; }
  }

  /**
   * Wait for the terrain once the world is there, and also for skins the first time.
   */
  private void settle() {
    long now = System.nanoTime();
    boolean first = waitStart == 0;
    if (first) waitStart = now;
    double waited = (now - waitStart) / 1e9;
    double most = begun && packsStep != LOADED ? scrubbing ? 0.3 : 1.5 : 5;
    if (waited < most && terrainMissing(first)) return;
    if (waited < 1.5 && packsStep == LOADED && Adapters.sound != null && !Adapters.sound.ready()) return;
    if (!begun && waited < SKIN_WAIT && game.skinsPending()) return;
    game.animations(stage.tick());
    PlayHooks.lastJump = stage + ", terrain " + Math.round(waited * 1000) + " ms";
    settled = true;
    begun = true;
    packsStep = 0;
    waitStart = 0;
    drawn = null;
  }

  /**
   * Whether terrain is still missing.
   *
   * <p>Sections are only built for what is drawn, so this draws a small picture which nobody sees.
   */
  private boolean terrainMissing(boolean first) {
    long until = System.nanoTime() + TERRAIN_BUDGET;
    boolean exporting = ReplayState.exporting;
    // this makes the renderer hand out more sections at once
    ReplayState.exporting = true;
    try {
      boolean missing = terrainMissingNow(first);
      while (missing && System.nanoTime() < until) missing = terrainMissingNow(false);
      return missing;
    } finally {
      ReplayState.exporting = exporting;
    }
  }

  private boolean terrainMissingNow(boolean first) {
    RenderAdapter render = Adapters.render;
    if (render == null) return false;
    int w = Math.max(16, width / 8), h = Math.max(16, height / 8);
    if (scratch == null || scratch.framebufferWidth != w || scratch.framebufferHeight != h) {
      if (scratch != null) scratch.deleteFramebuffer();
      scratch = render.newTarget(w, h, true);
    }
    ReplayState.scene = true;
    try {
      // the list of what is in view would never be finished if this ran each time
      if (first) render.terrainDirty();
      SavedView kept = render.beginScene(scratch, 1, view);
      try {
        render.renderWorld((float) partial, pose, false);
      } finally {
        render.endScene(kept);
      }
      return render.terrainPending() > 0;
    } finally {
      ReplayState.scene = false;
    }
  }

  private void picture() {
    boolean pause = !playing || !settled;
    if (pause != soundPaused) {
      soundPaused = pause;
      if (Adapters.sound != null) Adapters.sound.pause(pause);
      VoicePlayer voices = context.find(VoicePlayer.class);
      if (pause && voices != null) voices.stop();
    }
    if (!settled) return;
    if (stage == null) begun = true;
    ScenePainter painter = context.find(ScenePainter.class);
    if (painter == null || !asked) return;
    int clip = clipIndex();
    boolean searching = scrubbing || playing && rate < 0 || !playing && camera.current() != null;
    ExportSettings look = style != null && searching ? style.withBlur(false) : style;
    List<Object> now = Arrays.asList(stage, stage == null ? 0 : stage.tick(), partial, stage == null ? null : pose, view, project, clip, width, height,
        titles, stage == null ? time : 0, look);
    if (now.equals(drawn)) return;
    drawn = now;
    asked = false;
    boolean goesOn = playing && rate > 0 && unbroken && (clip == drawnClip || SoundRecorder.goesOn(project, clip));
    double passed = goesOn ? Math.max(0, time - drawnTime) / 20 : 0;
    unbroken = true;
    drawnTime = time;
    drawnClip = clip;
    ReplayState.scene = true;
    try {
      painter.size(width, height);
      frame = painter.draw(new Here(), view, project, time, titles, look, passed);
    } finally {
      ReplayState.scene = false;
    }
  }

  private void voice(byte[] payload) {
    VoicePlayer voices = context.find(VoicePlayer.class);
    Clip clip = PlayScene.clip;
    if (export != null) {
      SoundRecorder sound = context.find(SoundRecorder.class);
      if (sound != null) sound.voice(payload);
      return;
    }
    if (voices == null || clip == null || PlayScene.muted) return;
    voices.play(payload, 0, payload.length, clip.volume * clip.volume(SoundGroup.MICROPHONE), clip.speed.num * rate / clip.speed.den);
  }

  private void step(String what, Runnable work) {
    try {
      work.run();
    } catch (Throwable t) {
      EngineImpl.LOG.error("Leaving the replay: {}", what, t);
    }
  }

  /**
   * Leave the replay.
   *
   * <p>Every step runs, no matter what happened in the one before.
   */
  private void leave(boolean unload) {
    if (closed) return;
    closed = true;
    playing = false;
    export = null;
    PlayHooks.uiPass = false;
    step("threads", this::dropStage);
    step("state", () -> {
      ReplayState.scene = false;
      ReplayState.exporting = false;
      ReplayState.frameSeconds = 0;
      PlayScene.reset();
      PlayHooks.reset();
    });
    step("sound", () -> {
      VoicePlayer voices = context.find(VoicePlayer.class);
      if (voices != null) voices.stop();
      if (Adapters.sound != null) {
        Adapters.sound.stopAll();
        Adapters.sound.pause(false);
      }
    });
    if (unload) step("world", game::leaveWorld);
    step("connection", game::closeConnection);
    step("settings", () -> saved.restore(mc, game));
    step("resource packs", packs::restore);
    step("files", sources::close);
    step("pictures", () -> {
      if (scratch != null) scratch.deleteFramebuffer();
      scratch = null;
      ScenePainter painter = context.find(ScenePainter.class);
      if (painter != null) painter.release();
      frame = SceneFrame.NONE;
    });
    ReplayState.active = false;
    ReplayState.generation++;
    PlayHooks.session = null;
    PlayHooks.voice = null;
    step("options", () -> PlayHooks.releaseOptions(mc));
    step("listeners", () -> context.events().sessionClosed(reason));
    if (after != null) step("next screen", after);
    // vanilla cannot tick without both a world and a screen, and null opens the main menu
    if (unload) step("screen", () -> {
      if (mc.theWorld == null && mc.currentScreen == null) mc.displayGuiScreen(null);
    });
  }

  @Override
  public void close(Runnable next) {
    if (closed) {
      if (next != null) context.post(next);
      return;
    }
    closing = true;
    if (next != null) after = next;
  }

  private double inside(double t) {
    return t == t ? Math.max(0, Math.min(project.duration(), t)) : 0;
  }

  /**
   * Returns the exact source time under a timeline tick, limited to the clip.
   */
  private double sourceTime(int index, double t) {
    Clip clip = project.clips.get(index);
    double source = clip.start + (t - project.clipStart(index)) * clip.speed.num / clip.speed.den;
    // a timeline tick that came from a source tick must lead back to it, hence the 1e-6
    double whole = Math.rint(source);
    if (Math.abs(source - whole) < 1e-6) source = whole;
    return Math.max(clip.start, Math.min(clip.end - 0.001, source));
  }

  private CameraPath path(int clip) {
    if (paths.length != project.clips.size()) paths = new CameraPath[project.clips.size()];
    if (paths[clip] == null) paths[clip] = new CameraPath(Edits.activeKeys(project, clip), project.clips.get(clip).path);
    return paths[clip];
  }

  private void go(double t, boolean byUser) {
    double next = inside(t);
    boolean same = settled && next == time;
    time = next;
    if (byUser) backTime = next;
    if (same) return;
    settled = unbroken = false;
    waitStart = 0;
    if (byUser || playing) {
      if (Adapters.sound != null) Adapters.sound.stopAll();
      VoicePlayer voices = context.find(VoicePlayer.class);
      if (voices != null) voices.stop();
    }
  }

  @Override
  public void seek(double timelineTick) {
    queued = -1;
    scrubbing = false;
    go(timelineTick, true);
  }

  @Override
  public void scrub(double timelineTick) {
    scrubbing = true;
    if (settled) go(timelineTick, true);
    else queued = inside(timelineTick);
  }

  @Override
  public Project project() {
    return project;
  }

  @Override
  public void project(Project next) {
    if (next == null || next == project) return;
    project = next;
    paths = new CameraPath[next.clips.size()];
    sources.load(next);
    drawn = null;
    if (time <= next.duration()) return;
    time = next.duration();
    settled = false;
  }

  @Override
  public double time() {
    return queued >= 0 ? queued : time;
  }

  @Override
  public int duration() {
    return project.duration();
  }

  @Override
  public int clipIndex() {
    return project.clipIndexAt((int) time);
  }

  @Override
  public int sourceTick() {
    int clip = clipIndex();
    return clip < 0 ? 0 : (int) sourceTime(clip, time);
  }

  @Override
  public boolean settled() {
    return settled && queued < 0;
  }

  @Override
  public double seekProgress() {
    return settled() ? 1 : stage == null ? 0 : stage.progress() * 0.95;
  }

  @Override
  public boolean loadingPacks() {
    return packsStep != 0 && !settled;
  }

  @Override
  public boolean loadsPacksOnClose() {
    return packs.changed();
  }

  @Override
  public boolean playing() {
    return playing;
  }

  @Override
  public void play() {
    if (duration() == 0) return;
    double from = loop == null ? 0 : loop.start, to = loop == null ? duration() : loop.end;
    if (rate > 0 && (time >= duration() || loop != null && time >= to)) seek(from);
    backTime = time;
    playing = true;
  }

  @Override
  public void pause() {
    playing = false;
  }

  @Override
  public double rate() {
    return rate;
  }

  @Override
  public void rate(double next) {
    if (next == 0 || next != next) return;
    rate = Math.max(-8, Math.min(8, next));
    backTime = time;
  }

  @Override
  public void loop(Span timelineSpanOrNull) {
    loop = timelineSpanOrNull;
  }

  @Override
  public ViewOptions view() {
    return view;
  }

  @Override
  public void view(ViewOptions next) {
    if (next != null) view = next;
  }

  @Override
  public void style(ExportSettings next) {
    style = next;
  }

  @Override
  public void frameSize(int w, int h) {
    if (w < 1 || h < 1) return;
    width = Math.min(w, 16384);
    height = Math.min(h, 16384);
  }

  @Override
  public SceneFrame frame() {
    asked = true;
    return frame;
  }

  @Override
  public void titlePainter(TitlePainter painter) {
    titles = painter;
  }

  @Override
  public boolean muted() {
    return PlayScene.muted;
  }

  @Override
  public void muted(boolean next) {
    if (next && !PlayScene.muted && Adapters.sound != null) Adapters.sound.stopAll();
    PlayScene.muted = next;
  }

  @Override
  public FreeCamera freeCamera() {
    return camera;
  }

  @Override
  public CameraPose shownPose() {
    CameraPose flown = camera.current();
    return flown != null ? flown : pose != null ? pose : playerPose();
  }

  @Override
  public CameraPose playerPose() {
    CameraPose eye = game.worldReady() ? game.eye(PlayScene.view, (float) partial) : null;
    return eye == null ? new CameraPose(0, 64, 0, 0, 0, 0, PlayScene.fovSetting) : eye;
  }

  @Override
  public CameraPose pathPose(int clipIndex, double sourceTick) {
    if (clipIndex < 0 || clipIndex >= project.clips.size()) return null;
    boolean here = stage != null && clipIndex == clipIndex() && Math.abs(stage.tick() + partial - sourceTick) < 0.01;
    return path(clipIndex).at(sourceTick, here ? playerPose() : null);
  }

  @Override
  public List<ReplayError> problems() {
    return problems.list();
  }

  @Override
  public void begin(Project next, Runnable eachLoop) {
    if (export != null) throw new IllegalStateException("already exporting");
    keptProject = project;
    keptTime = time;
    playing = false;
    queued = -1;
    project = next;
    paths = new CameraPath[next.clips.size()];
    sources.load(next);
    export = eachLoop;
    PlayHooks.exportClock();
  }

  @Override
  public void prepare(int clip, int sourceTick, boolean fresh) {
    exportClip = clip;
    // things that count from the last picture, such as numbers in the HUD, need a picture and a tick of the new place
    // first
    exportTick = fresh ? sourceTick - 2 : sourceTick;
    restart = fresh;
    settled = false;
    waitStart = 0;
  }

  @Override
  public boolean ready() {
    if (settled) return true;
    double source = exportTick;
    if (!aim(exportClip, source)) return false;
    if (stage == null) return settled = true;
    if (restart) stage.restart(exportTick);
    restart = false;
    stage.seeking = true;
    if (!work(exportClip, source, 50_000_000) || !stage.arrived()) return false;
    stage.seeking = false;
    boolean first = waitStart == 0;
    if (first) waitStart = System.nanoTime();
    double waited = (System.nanoTime() - waitStart) / 1e9;
    boolean missing = terrainMissing(first);
    if (waited < 15 && missing || waited < SKIN_WAIT && game.skinsPending()) return false;
    game.animations(stage.tick());
    return settled = true;
  }

  @Override
  public void advanceTo(double sourceTick) {
    if (stage == null) return;
    Clip clip = project.clips.get(exportClip);
    double source = Math.max(clip.start, Math.min(clip.end - 0.001, sourceTick));
    stage.seeking = false;
    PlayHooks.inScene(() -> {
      stage.target((int) source);
      while (!stage.arrived()) stage.work(System.nanoTime() + 1_000_000_000L);
      prepare(exportClip, source - stage.tick());
      return null;
    });
    world = mc.theWorld;
  }

  @Override
  public float partial() {
    return (float) partial;
  }

  @Override
  public CameraPose pose() {
    return pose;
  }

  @Override
  public CameraPose ears() {
    if (pose != null) return pose;
    if (!game.worldReady()) return playerPose();
    ViewSample head = new ViewSample();
    head.yaw = PlayScene.view.yaw;
    head.pitch = PlayScene.view.pitch;
    return game.eye(head, (float) partial);
  }

  @Override
  public void end() {
    if (export == null) return;
    export = null;
    PlayHooks.previewClock();
    if (stage != null) stage.exported();
    project = keptProject;
    paths = new CameraPath[project.clips.size()];
    settled = false;
    drawn = null;
    go(keptTime, true);
  }
}
