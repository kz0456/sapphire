package dev.replay.export;

import dev.replay.adapter.RenderAdapter;
import dev.replay.api.EncoderInfo;
import dev.replay.api.ExportEstimate;
import dev.replay.api.ExportJob;
import dev.replay.api.ExportProgress;
import dev.replay.api.ExportSettings;
import dev.replay.api.Exporter;
import dev.replay.api.FfmpegSetup;
import dev.replay.api.Job;
import dev.replay.api.Project;
import dev.replay.api.ReplayError;
import dev.replay.api.ReplayError.Code;
import dev.replay.api.SceneFrame;
import dev.replay.api.TitlePainter;
import dev.replay.engine.EngineContext;
import dev.replay.engine.WorkJob;
import java.io.File;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Executor;

final class ExporterImpl implements Exporter {
  private static final long SPARE = 1L << 30;

  /**
   * The largest size of a video.
   *
   * <p>With supersampling the picture is drawn at twice this.
   */
  private static final int LARGEST = 8192;

  private final EngineContext context;
  private final RenderAdapter adapter;
  private final FfmpegSetupImpl setup;
  private final Executor threads;
  private WorkJob<List<EncoderInfo>> probing;
  private ExportRun running;

  ExporterImpl(EngineContext context, RenderAdapter adapter, FfmpegSetupImpl setup, Executor threads) {
    this.context = context;
    this.adapter = adapter;
    this.setup = setup;
    this.threads = threads;
  }

  @Override
  public synchronized Job<List<EncoderInfo>> encoders() {
    if (probing != null && probing.state() == Job.State.RUNNING) return probing;
    WorkJob<List<EncoderInfo>> job = probing = context.job();
    threads.execute(() -> {
      Encoders encoders = setup.encoders();
      if (encoders == null) {
        job.fail(ReplayError.of(Code.FFMPEG_MISSING));
        return;
      }
      encoders.testAll(threads, () -> job.state() != Job.State.RUNNING, job::progress, list -> {
        if (list != null) job.done(list);
      });
    });
    return job;
  }

  @Override
  public ExportEstimate estimate(Project project, ExportSettings settings) {
    ReplayError problem = problem(project, settings);
    if (project.duration() == 0) return new ExportEstimate(0, 0, 0, free(context.folder()), -1, 0, problem);
    Timeline timeline = new Timeline(project, settings.fpsNum, settings.fpsDen);
    long[] size = SizePlan.bytes(timeline, settings);
    long least = SizePlan.smallest(timeline, settings);
    if (problem == null && settings.targetBytes > 0 && settings.targetBytes < least)
      problem = new ReplayError(Code.LIMIT_TOO_SMALL, "", least);
    long temporary = SizePlan.temporary(timeline, settings);
    File target = settings.file == null ? Names.folder(context) : settings.file.getAbsoluteFile();
    long freeThere = free(target), freeHere = free(context.folder());
    boolean same = sameDisk(target, context.folder());
    long here = temporary + (same ? size[1] : 0) + SPARE;
    if (problem == null && freeHere < here) problem = new ReplayError(Code.DISK_LOW, "", here);
    if (problem == null && !same && freeThere < size[1] + SPARE)
      problem = new ReplayError(Code.DISK_LOW, "", size[1] + SPARE);
    return new ExportEstimate(size[0], size[1], temporary, Math.min(freeHere, freeThere),
        Pace.secondsFor(settings, timeline.frames, project.clips.size()), timeline.frames, problem);
  }

  private static File existing(File file) {
    File f = file.getAbsoluteFile();
    while (f != null && !f.exists()) f = f.getParentFile();
    return f;
  }

  /**
   * Returns the free space. An unknown amount counts as enough.
   */
  private static long free(File file) {
    File f = existing(file);
    long free = f == null ? 0 : Trash.free.applyAsLong(f);
    return free > 0 || f != null && f.getTotalSpace() > 0 ? free : Long.MAX_VALUE;
  }

  private static boolean sameDisk(File a, File b) {
    try {
      return java.nio.file.Files.getFileStore(existing(a).toPath())
          .equals(java.nio.file.Files.getFileStore(existing(b).toPath()));
    } catch (java.io.IOException | RuntimeException e) {
      return true;
    }
  }

  private ReplayError problem(Project project, ExportSettings s) {
    if (project.duration() == 0) return ReplayError.of(Code.PROJECT_EMPTY);
    if (!s.codec.fits(s.container)) return new ReplayError(Code.FORMAT_UNSUPPORTED, s.codec + " in " + s.container, 0);
    if (s.targetBytes > 0 && !s.codec.canTargetSize())
      return new ReplayError(Code.FORMAT_UNSUPPORTED, s.codec + " has no size limit", 0);
    if (Encoder.candidates(s, false).isEmpty())
      return new ReplayError(Code.FORMAT_UNSUPPORTED, s.codec + " in " + s.colour, 0);
    int most = Math.min(LARGEST, adapter.maxSize()) / (s.supersample ? 2 : 1);
    if (s.width > most || s.height > most) return new ReplayError(Code.SIZE_UNSUPPORTED, "", most);
    if (setup.state() == FfmpegSetup.State.MISSING) return ReplayError.of(Code.FFMPEG_MISSING);
    return null;
  }

  @Override
  public ExportJob start(Project project, ExportSettings settings, TitlePainter painter) {
    if (running() != null) return failed(ReplayError.of(Code.BUSY));
    ReplayError problem = estimate(project, settings).problem;
    // it may have been installed since
    if (problem != null && problem.code != Code.FFMPEG_MISSING) return failed(problem);
    running = new ExportRun(context, adapter, setup, threads, project, settings, painter);
    running.start();
    return running;
  }

  @Override
  public File folder() {
    return Names.folder(context);
  }

  @Override
  public ExportJob running() {
    if (running != null && running.closed()) running = null;
    return running;
  }

  /**
   * Invoked when the game closes.
   */
  void shutdown() {
    if (running == null) return;
    running.cancel();
    running.close();
  }

  private ExportJob failed(ReplayError error) {
    class Failed extends WorkJob<File> implements ExportJob {
      Failed() {
        super(context::post);
      }

      @Override
      public ExportProgress status() {
        return new ExportProgress(ExportProgress.Phase.PREPARING, 0, 0, 0, 0, 0, 0, "", 0, Collections.emptySet());
      }

      @Override
      public SceneFrame preview() {
        return SceneFrame.NONE;
      }
    }
    Failed job = new Failed();
    job.fail(error);
    return job;
  }
}
