package dev.replay.export;

import dev.replay.adapter.RenderAdapter;
import dev.replay.adapter.SavedView;
import dev.replay.api.CameraPose;
import dev.replay.api.Clip;
import dev.replay.api.ExportJob;
import dev.replay.api.ExportProgress;
import dev.replay.api.ExportProgress.Phase;
import dev.replay.api.ExportProgress.Warning;
import dev.replay.api.ExportSettings;
import dev.replay.api.Job;
import dev.replay.api.Player;
import dev.replay.api.PlayerSession;
import dev.replay.api.Project;
import dev.replay.api.ReplayError;
import dev.replay.api.ReplayError.Code;
import dev.replay.api.SceneFrame;
import dev.replay.api.TitlePainter;
import dev.replay.engine.EngineContext;
import dev.replay.engine.EngineImpl;
import dev.replay.engine.WorkJob;
import dev.replay.play.FrameSource;
import dev.replay.render.Blend;
import dev.replay.render.Decor;
import dev.replay.render.Foreign;
import dev.replay.render.Pass;
import dev.replay.render.PixelReader;
import dev.replay.render.Scene;
import dev.replay.sound.SoundRecorder;
import dev.sapphire.replay.ReplayState;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executor;
import net.minecraft.client.Minecraft;

/**
 * One export from start to end.
 *
 * <p>The pictures are drawn on the client thread, a few in every game loop. Everything that waits for files or ffmpeg runs
 * on a worker. {@code cancel()} can be called on any thread at any time.
 */
final class ExportRun extends WorkJob<File> implements ExportJob {
  private static final long LOOP_NANOS = 50_000_000;
  private static final long LOW_SPACE = 300L << 20;
  private static final long BLUR_MEMORY = 512L << 20;

  private final EngineContext context;
  private final RenderAdapter adapter;
  private final FfmpegSetupImpl setup;
  private final Executor threads;
  private final Project project;
  private final ExportSettings settings;
  private final TitlePainter painter;
  private final Timeline timeline;
  private final TerrainWait terrain = new TerrainWait();
  private final Pace pace = new Pace();
  private final Set<Warning> warnings = Collections.synchronizedSet(EnumSet.noneOf(Warning.class));

  private volatile Phase phase = Phase.PREPARING;

  /**
   * Whether the export was canceled or failed, so there is only cleanup left.
   */
  private volatile boolean stopped;
  private volatile Trash temp;
  private volatile VideoSink sink;
  private volatile File target, part;
  private volatile Encoders encoders;
  private volatile Encoder encoder;
  private long bitRate;
  private File video;

  /**
   * Where the pictures come from. Must be used from the client thread.
   */
  private FrameSource source;
  private SoundRecorder sound;
  private Compositor picture;
  private boolean begun;
  private boolean soundOn;

  /**
   * Whether ffmpeg is not running yet, or is being restarted.
   */
  private boolean paused = true;

  /**
   * Whether the session was opened for this export.
   */
  private boolean opened;
  private boolean closed;
  private int loopsWithoutCall;
  private boolean blur;

  /**
   * How many pictures the shutter stays open for.
   */
  private double open = 1;

  /**
   * Whether a previous picture of the same scene exists, for the Phosphor and Unity blurs.
   */
  private boolean glows;
  private int clip;
  private boolean clipReady;
  private int frame;
  private int samples;
  private int sample;
  private boolean placed;

  /**
   * Whether the world of this picture was drawn before, but was incomplete.
   */
  private boolean tried;

  /**
   * The amount of pictures of the video which started to be read back.
   */
  private int read;

  /**
   * The destination of the pictures being read back, as the clip or -1 and the index.
   */
  private final List<int[]> way = new ArrayList<>();
  private int storedBefore;
  private boolean allDrawn;
  private volatile int written;
  private int[] pixels;
  private RandomAccessFile overlapFile;
  private File overlapName;
  private long lastPreview;
  private long lastSpace;
  private volatile boolean spaceLow;

  ExportRun(EngineContext context, RenderAdapter adapter, FfmpegSetupImpl setup, Executor threads, Project project,
      ExportSettings settings, TitlePainter painter) {
    super(context::post);
    this.context = context;
    this.adapter = adapter;
    this.setup = setup;
    this.threads = threads;
    this.project = project;
    this.settings = settings;
    this.painter = painter;
    timeline = new Timeline(project, settings.fpsNum, settings.fpsDen);
  }

  void start() {
    onCancel(this::stop);
    threads.execute(() -> guarded(this::prepareFiles));
    context.post(this::watch);
  }

  /**
   * Stop the export. The rest happens in {@link #watch()}.
   *
   * <p>Can be called on any thread.
   */
  private void stop() {
    stopped = true;
    VideoSink s = sink;
    if (s != null) threads.execute(s::kill);
  }

  private void failed(Code code, String detail, long number) {
    if (state() != State.RUNNING) return;
    EngineImpl.LOG.warn("The export stopped: {} {}", code, detail);
    fail(new ReplayError(code, Ffmpeg.brief(detail), number));
    stop();
  }

  private interface Work {
    void run() throws Exception;
  }

  private void guarded(Work work) {
    try {
      if (!stopped) work.run();
    } catch (Encoders.Refused e) {
      if (!stopped) failed(e.error.code, e.error.detail, e.error.number);
    } catch (IOException e) {
      if (!stopped) failed(space() ? Code.IO : Code.DISK_FULL, e.toString(), 0);
    } catch (OutOfMemoryError e) {
      failed(Code.SIZE_UNSUPPORTED, "Not enough memory: " + e.getMessage(), 0);
    } catch (Exception | LinkageError e) {
      EngineImpl.LOG.error("Export", e);
      failed(Code.INTERNAL, e.toString(), 0);
    }
  }

  /**
   * Invoked on every game loop until everything is cleaned up, whatever happens to the player.
   */
  private void watch() {
    if (closed) return;
    // the session was closed
    if (begun && !stopped && ++loopsWithoutCall > 3) cancel();
    if (stopped) {
      close();
      return;
    }
    context.post(this::watch);
  }

  /**
   * Release everything.
   *
   * <p>Must be called on the client thread.
   */
  void close() {
    if (closed) return;
    closed = true;
    endPictures();
    if (sound != null && soundOn) quietly(sound::abort);
    soundOn = false;
    VideoSink s = sink;
    Trash t = temp;
    File p = part;
    Runnable files = () -> {
      if (s != null) s.kill();
      if (p != null) Trash.delete(p);
      if (t != null) t.delete();
    };
    threads.execute(files);
  }

  boolean closed() {
    return closed;
  }

  private static void quietly(Work work) {
    try {
      work.run();
    } catch (Exception | LinkageError e) {
      EngineImpl.LOG.error("Ending an export", e);
    }
  }

  private void endPictures() {
    if (picture != null) quietly(picture::free);
    picture = null;
    closeOverlap();
    if (!begun) return;
    begun = false;
    ReplayState.exporting = false;
    if (settings.unity > 0) Foreign.unityOver();
    ReplayState.frameSeconds = 0;
    System.clearProperty("sapphire.rendering");
    // the session is gone
    if (loopsWithoutCall > 3) return;
    quietly(source::end);
    Player player = context.find(Player.class);
    if (opened && player != null && player.session() != null) quietly(() -> player.session().close(null));
  }

  private void prepareFiles() throws Exception {
    Trash.sweep(context.folder());
    Trash made = new Trash(context.folder());
    temp = made;
    // fail for a folder that cannot be used now rather than after all the work. two games can also save here at once.
    target = Names.target(context, project, settings);
    part = File.createTempFile(target.getName() + ".", ".part", target.getParentFile());
    made.also(part);
    if (stopped) {
      Trash.delete(part);
      made.delete();
      return;
    }
    encoders = setup.encoders();
    if (encoders == null) {
      failed(Code.FFMPEG_MISSING, "", 0);
      return;
    }
    progress(0.005);
    phase = Phase.PROBING;
    bitRate = SizePlan.bitRate(timeline, settings, streams());
    encoder = encoders.choose(settings, bitRate, false, () -> stopped);
    if (!settings.encoder.isEmpty() && !encoder.name.equals(settings.encoder)) warnings.add(Warning.ENCODER_FELL_BACK);
    progress(0.01);
    phase = Phase.PREPARING;
    context.post(() -> guarded(this::open));
  }

  private int streams() {
    return settings.container == ExportSettings.Container.WEBM || settings.targetBytes > 0 ? 1 : 3;
  }

  private void open() {
    Player player = context.find(Player.class);
    PlayerSession session = player == null ? null : player.session();
    if (player != null && session == null) {
      player.open(project, timeline.from).onEnd(job -> {
        if (stopped) return;
        opened = job.state() == Job.State.DONE;
        if (opened) guarded(this::begin);
        else if (job.error() == null) cancel();
        else failed(job.error().code, job.error().detail, job.error().number);
      });
      return;
    }
    guarded(this::begin);
  }

  private void begin() throws IOException {
    source = context.find(FrameSource.class);
    if (source == null) {
      failed(Code.INTERNAL, "No player", 0);
      return;
    }
    if (settings.sound) sound = context.find(SoundRecorder.class);
    picture = new Compositor(adapter, settings.width, settings.height, oversize());
    if (settings.unity > 0) blur = settings.blur && Foreign.unity(settings.unity, false, true);
    else if (settings.resample > 0) blur = settings.blur && picture.prepareResampling();
    else blur = settings.blur && picture.prepareBlur(settings.phosphor > 0, open = shutter());
    if (settings.blur && !blur) warnings.add(Warning.BLUR_UNAVAILABLE);
    source.begin(project, () -> guarded(this::loop));
    begun = true;
    loopsWithoutCall = 0;
    ReplayState.exporting = true;
    System.setProperty("sapphire.rendering", "true");
    first();
  }

  private int oversize() {
    return settings.supersample ? 2 : 1;
  }

  /**
   * Returns how many pictures the shutter stays open for.
   *
   * <p>Each picture which shares its blur with later ones is kept on the graphics card, so this is limited by its memory.
   */
  private double shutter() {
    double each = 8.0 * settings.width * settings.height * oversize() * oversize();
    return Math.min(settings.open(), Math.max(1, Math.floor(BLUR_MEMORY / each) - 1));
  }

  /**
   * Start with the first frame.
   *
   * <p>This also happens after the encoder was changed.
   */
  private void first() throws IOException {
    video = new File(temp.folder, "video-" + encoder.name + encoder.videoSuffix());
    List<String> command = new ArrayList<>(Arrays.asList("-loglevel", "error", "-nostats", "-f", "rawvideo",
        "-pixel_format", "bgr0", "-video_size", settings.width + "x" + settings.height, "-framerate",
        settings.fpsNum + "/" + settings.fpsDen, "-i", "pipe:0"));
    command.addAll(encoder.arguments(settings, bitRate));
    Collections.addAll(command, "-y", video.getPath());
    sink = new VideoSink(encoders.ffmpeg.command(command));
    if (sound != null) {
      sound.begin(project, settings, timeline.sample(timeline.frames), new File(temp.folder, "sound.f32"),
          streams() > 1 ? new File(temp.folder, "microphone.f32") : null);
      soundOn = true;
    }
    phase = Phase.RENDERING;
    frame = read = written = storedBefore = 0;
    way.clear();
    allDrawn = false;
    clip = -1;
    nextClip();
    paused = false;
  }

  private void nextClip() {
    int before = clip;
    do clip++; while (clip < project.clips.size() && timeline.first(clip) >= timeline.last(clip));
    if (clip == project.clips.size()) {
      allDrawn = true;
      return;
    }
    frame = timeline.first(clip);
    samples = blur && !project.clips.get(clip).skipBlur ? settings.drawn() : 1;
    sample = 0;
    placed = clipReady = false;
    pace.clipStarts();
    boolean goesOn = clip == before + 1 && before >= 0 && SoundRecorder.goesOn(project, clip);
    if (!goesOn) glows = false;
    if (!goesOn || project.clips.get(clip).skipBlur) picture.cut();
    if (!goesOn && soundOn) sound.jump();
    int start = (int) timeline.source(clip, Math.max(timeline.tick(frame), project.clipStart(clip)));
    source.prepare(clip, Math.max(project.clips.get(clip).start, start), !goesOn);
  }

  /**
   * Invoked once per game loop. Draws pictures for a limited time, so the window stays responsive.
   */
  private void loop() throws Exception {
    loopsWithoutCall = 0;
    if (stopped || paused) return;
    long end = System.nanoTime() + LOOP_NANOS;
    watchSpace();
    if (spaceLow) {
      failed(Code.DISK_FULL, "", 0);
      return;
    }
    while (!stopped && step(end)) if (System.nanoTime() >= end) break;
    double done = (read + storedBefore) / (double) (timeline.frames + storedAll());
    if (phase == Phase.RENDERING) {
      progress(0.02 + 0.95 * done);
      eta(pace.millisLeft(timeline.frames + storedAll() - read - storedBefore, project.clips.size() - 1 - clip));
    }
  }

  private int storedAll() {
    int all = 0;
    for (int i = 0; i < project.clips.size(); i++)
      all += Math.max(0, timeline.last(i) - Math.max(timeline.first(i), timeline.overlap(i)));
    return all;
  }

  /**
   * Do the next step.
   *
   * @return Whether there is more to do in this loop.
   */
  private boolean step(long end) throws Exception {
    if (sink.failed() != null) {
      encoderFailed();
      return false;
    }
    collect(false);
    if (allDrawn) return finishPictures();
    if (!clipReady) {
      if (!source.ready()) return false;
      clipReady = true;
      terrain.reset();
      pace.clipReady();
      if (Minecraft.getMinecraft().theWorld == null) warnings.add(Warning.CLIPS_MISSING);
    }
    if (!room(end)) return false;
    if (!draw(end)) {
      // the world needs a moment
      Thread.sleep(1);
      return true;
    }
    if (++frame >= timeline.last(clip)) nextClip();
    return true;
  }

  /**
   * Wait for a free buffer, but not longer than this loop may take.
   */
  private boolean room(long end) throws Exception {
    while (!picture.reader.ready()) {
      if (picture.reader.pending() >= 3) collect(true);
      if (picture.reader.ready()) return true;
      long left = (end - System.nanoTime()) / 1_000_000;
      if (left <= 0) return false;
      take(sink.returned(Math.min(left, 10)));
      if (sink.failed() != null) return false;
    }
    return true;
  }

  private void take(PixelReader.Slot slot) {
    if (slot == null) return;
    picture.reader.giveBack(slot);
    written++;
  }

  /**
   * Pass pictures which were read back to the writer.
   *
   * @param one Whether to wait for the oldest.
   */
  private void collect(boolean one) throws Exception {
    for (PixelReader.Slot slot; (slot = sink.returned(0)) != null;) take(slot);
    while (picture.reader.pending() > 0 && (one || picture.reader.pending() >= 3)) {
      one = false;
      PixelReader.Slot slot = picture.reader.finish();
      int[] to = way.remove(0);
      if (slot.pixels == null) throw new IllegalStateException("The graphics card lost a picture");
      sink.add(slot, to[0] < 0 ? null : overlapOf(to[0]), to[1]);
    }
  }

  private File overlapOf(int clip) {
    return new File(temp.folder, "overlap-" + clip + ".raw");
  }

  /**
   * Draw the current frame.
   *
   * @return Whether it is finished. If not, the world or a stored picture is incomplete, or the time is up.
   */
  private boolean draw(long end) throws Exception {
    Clip c = project.clips.get(clip);
    double tick = timeline.tick(frame);
    // the next clip will be drawn over it
    boolean under = frame >= timeline.overlap(clip);
    int before = clip - 1;
    int first = timeline.first(clip);
    while (before >= 0 && timeline.first(before) >= timeline.last(before)) before--;
    boolean over = before >= 0 && frame < timeline.last(before);
    int stored = over ? timeline.last(before) - first : 0;
    if (over && sink.kept() < storedBefore) {
      collect(true);
      return false;
    }
    while (true) {
      double moment = tick + timeline.step() * Math.min(1, open) * sample / samples;
      if (!placed) {
        // pictures of one frame share its time, or that of the shutter
        ReplayState.frameSeconds = 1 / settings.fps() / samples;
        source.advanceTo(timeline.source(clip, moment));
        if (soundOn && sample == 0) sound.frame(timeline.sample(frame), clip, ears());
        placed = true;
        tried = false;
        if (sample == 0) terrain.newPicture();
      }
      boolean last = sample == samples - 1;
      if (!drawSample(c, tick, last, over ? frame - first : -1, stored, before, under)) return false;
      placed = false;
      sample++;
      if (last) break;
      if (sink.failed() != null || System.nanoTime() > end) return false;
    }
    sample = 0;
    picture.finishPicture();
    picture.read();
    way.add(under ? new int[] {clip, frame - timeline.overlap(clip)} : new int[] {-1, 0});
    if (under) storedBefore++;
    else read++;
    pace.frame(samples);
    long now = System.nanoTime();
    if (settings.showPreview && now - lastPreview > 100_000_000) {
      lastPreview = now;
      picture.updatePreview();
    }
    return true;
  }

  private CameraPose ears() {
    CameraPose pose = source.pose();
    return pose != null ? pose : context.find(Player.class).session().playerPose();
  }

  private boolean drawSample(Clip c, double tick, boolean last, int stored, int storedCount, int before, boolean under)
      throws IOException {
    CameraPose pose = source.pose();
    Scene.fixedHud = !settings.scaleGui;
    Scene.oversize = oversize();
    int width = picture.scene.framebufferWidth, height = picture.scene.framebufferHeight;
    int guiScale = Scene.guiScale(settings.view, settings.height) * Scene.oversize;
    ReplayState.scene = true;
    SavedView saved = adapter.beginScene(picture.scene, guiScale, settings.view);
    try {
      if (Minecraft.getMinecraft().theWorld == null) {
        picture.fill(0);
      } else {
        picture.grading.begin(settings.grade);
        boolean smear = blur && settings.unity > 0 && !c.skipBlur && Foreign.unity(settings.unity, tried, !glows);
        adapter.renderWorld(source.partial(), pose, false);
        if (smear) Foreign.unityDone();
        tried = true;
        if (terrain.incomplete(adapter.terrainPending())) return false;
        if (terrain.timeouts() > 0) warnings.add(Warning.TERRAIN_INCOMPLETE);
      }
      boolean resamples = blur && settings.resample > 0 && !c.skipBlur;
      if (resamples) {
        overlay(pose);
        picture.add(sample == 0);
        if (!last) return true;
        picture.average(samples);
        picture.scene.bindFramebuffer(true);
      } else if (blur && settings.phosphor == 0 && settings.unity == 0 && !c.skipBlur) {
        picture.accumulate(sample == 0, 1F / samples);
        if (!last) return true;
        picture.resolve(open);
        picture.scene.bindFramebuffer(true);
      } else if (blur && settings.unity > 0) {
        glows = !c.skipBlur;
      } else if (blur && settings.phosphor > 0) {
        picture.glow(glows && !c.skipBlur ? Blend.keep(settings.phosphor, 1 / settings.fps(), settings.fps()) : 0);
        glows = true;
        picture.scene.bindFramebuffer(true);
      }
      if (!resamples) overlay(pose);
      Decor.fade(picture.scene.framebufferObject, width, height, Decor.black(project, clip, tick));
      if (stored >= 0) picture.mixIn(stored(before, stored), 1 - (stored + 1F) / (storedCount + 1));
      if (!under) {
        picture.scene.bindFramebuffer(true);
        Decor.titles(project, tick, painter, width, height);
      }
      Pass.begin(picture.scene.framebufferObject, width, height);
      Pass.opaque();
      Pass.end();
      return true;
    } finally {
      picture.grading.stop();
      adapter.endScene(saved);
      ReplayState.scene = false;
      Scene.fixedHud = false;
      Scene.oversize = 1;
    }
  }

  /**
   * Draw what lies over the world, and grade the colors.
   */
  private void overlay(CameraPose pose) {
    if (Minecraft.getMinecraft().theWorld == null) return;
    if (pose == null || settings.view.hudInFreeCamera) adapter.renderOverlay(source.partial());
    picture.grading.finish(picture.scene, settings.grade);
  }

  /**
   * Read a picture of the previous clip from its file.
   */
  private int[] stored(int clip, int index) throws IOException {
    File file = overlapOf(clip);
    if (!file.equals(overlapName)) {
      closeOverlap();
      overlapFile = new RandomAccessFile(file, "r");
      overlapName = file;
    }
    if (pixels == null) pixels = new int[settings.width * settings.height];
    byte[] row = new byte[Math.min(1 << 20, pixels.length * 4)];
    overlapFile.seek((long) index * pixels.length * 4);
    for (int at = 0; at < pixels.length;) {
      int n = Math.min(row.length, (pixels.length - at) * 4);
      overlapFile.readFully(row, 0, n);
      ByteBuffer.wrap(row, 0, n).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer().get(pixels, at, n / 4);
      at += n / 4;
    }
    return pixels;
  }

  private void closeOverlap() {
    if (overlapFile == null) return;
    try {
      overlapFile.close();
    } catch (IOException e) {
      // it is deleted with its folder
    }
    Trash.delete(overlapName);
    overlapFile = null;
    overlapName = null;
  }

  private void encoderFailed() throws IOException {
    String why = sink.failed();
    if (!space()) {
      failed(Code.DISK_FULL, why, 0);
      return;
    }
    if (!encoder.hardware || warnings.contains(Warning.ENCODER_FELL_BACK)) {
      failed(Code.FFMPEG_FAILED, why, 0);
      return;
    }
    EngineImpl.LOG.warn("{} failed, starting again with the processor: {}", encoder.name, why);
    warnings.add(Warning.ENCODER_FELL_BACK);
    if (soundOn) sound.abort();
    soundOn = false;
    VideoSink old = sink;
    closeOverlap();
    paused = true;
    phase = Phase.PROBING;
    Encoder broken = encoder;
    threads.execute(() -> guarded(() -> {
      old.kill();
      Trash.delete(video);
      encoder = encoders.choose(settings.withEncoder(""), bitRate, true, () -> stopped);
      if (encoder == broken) throw new IOException(why);
      context.post(() -> guarded(() -> {
        if (picture == null) return;
        // the old writer kept some of its buffers
        picture.freshReader();
        first();
      }));
    }));
  }

  private boolean finishPictures() throws Exception {
    if (picture.reader.pending() > 0) {
      collect(true);
      return true;
    }
    if (written < read + storedBefore) {
      PixelReader.Slot slot = sink.returned(10);
      take(slot);
      return slot != null;
    }
    sink.end();
    phase = Phase.FINISHING;
    Job<Long> soundJob = soundOn ? sound.finish() : null;
    endPictures();
    threads.execute(() -> guarded(() -> finish(soundJob)));
    return false;
  }

  private void finish(Job<Long> soundJob) throws Exception {
    while (!sink.ended() || soundJob != null && soundJob.state() == Job.State.RUNNING) {
      if (stopped) {
        if (soundJob != null) soundJob.cancel();
        return;
      }
      Thread.sleep(10);
    }
    if (sink.failed() != null) {
      failed(space() ? Code.FFMPEG_FAILED : Code.DISK_FULL, sink.failed(), 0);
      return;
    }
    if (soundJob != null && soundJob.state() == Job.State.FAILED) {
      failed(soundJob.error().code, soundJob.error().detail, soundJob.error().number);
      return;
    }
    soundOn = false;
    progress(0.975);
    Mux mux = new Mux(encoders.ffmpeg, settings, timeline, temp.folder, () -> stopped);
    mux.write(video, encoder, bitRate, part, done -> progress(0.975 + 0.024 * done));
    if (soundJob != null && sound.simple()) warnings.add(Warning.SIMPLE_AUDIO);
    if (stopped) {
      Trash.delete(part);
      return;
    }
    File file = Names.move(part, target);
    part = null;
    long started = pace.started();
    EngineImpl.LOG.info("Exported {} frames with {} in {} s: {}", timeline.frames, encoder.name,
        (System.nanoTime() - started) / 1_000_000_000, Ffmpeg.brief(file.getPath()));
    pace.remember(settings);
    temp.delete();
    context.post(() -> closed = true);
    done(file);
    // canceled at the last moment
    if (state() != State.DONE) Trash.delete(file);
  }

  private void watchSpace() {
    long now = System.nanoTime();
    if (now - lastSpace < 5_000_000_000L) return;
    lastSpace = now;
    threads.execute(() -> spaceLow = !space());
  }

  private boolean space() {
    Trash t = temp;
    return t == null || Trash.free.applyAsLong(t.folder) > LOW_SPACE;
  }

  @Override
  public ExportProgress status() {
    Encoder e = encoder;
    VideoSink s = sink;
    int frames = state() == State.DONE ? timeline.frames : Math.min(timeline.frames, read);
    long bytes = state() == State.DONE && result() != null ? result().length() : s == null || video == null ? 0
        : video.length();
    Set<Warning> said;
    synchronized (warnings) {
      said = warnings.isEmpty() ? EnumSet.noneOf(Warning.class) : EnumSet.copyOf(warnings);
    }
    return new ExportProgress(phase, frames, timeline.frames, Math.max(0, Math.min(clip, project.clips.size() - 1)),
        project.clips.size(), pace.framesPerSecond(), bytes, e == null ? "" : e.name, terrain.timeouts(), said);
  }

  @Override
  public SceneFrame preview() {
    return picture == null ? SceneFrame.NONE : picture.preview();
  }
}
