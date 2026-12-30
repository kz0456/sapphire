package dev.replay.engine.fake;

import dev.replay.api.CameraPose;
import dev.replay.api.ExportEstimate;
import dev.replay.api.ExportJob;
import dev.replay.api.ExportProgress;
import dev.replay.api.ExportProgress.Phase;
import dev.replay.api.ExportProgress.Warning;
import dev.replay.api.ExportSettings;
import dev.replay.api.Project;
import dev.replay.api.ReplayError;
import dev.replay.api.SceneFrame;
import dev.replay.engine.EngineContext;
import dev.replay.engine.WorkJob;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.EnumSet;
import java.util.Set;

/**
 * Goes through all phases by the clock, then writes a dummy file.
 */
final class FakeExport extends WorkJob<File> implements ExportJob {
  static final double SECONDS = Double.parseDouble(Fake.option("exportSeconds", "20"));
  private static final double PREPARING = 1.5, PROBING = 1.5, FINISHING = 1.5;

  private final EngineContext context;
  private final Project project;
  private final ExportSettings settings;
  private final ExportEstimate estimate;
  private final String encoder;
  private final FakeScene scene = new FakeScene();
  private final Set<Warning> warnings = EnumSet.noneOf(Warning.class);
  private double start = Fake.seconds();
  private int shownFrame = -1;
  private boolean fellBack;

  FakeExport(EngineContext context, Project project, ExportSettings settings, ExportEstimate estimate, String encoder) {
    super(context::post);
    this.context = context;
    this.project = project;
    this.settings = settings;
    this.estimate = estimate;
    this.encoder = encoder;
    scene.size(settings.width, settings.height);
    Fake.each(context, this::step);
  }

  private boolean step() {
    if (state() != State.RUNNING) {
      scene.release();
      return false;
    }
    double rendered = rendered();
    progress(phase() == Phase.PREPARING || phase() == Phase.PROBING ? 0.01 : 0.02 + 0.95 * rendered);
    eta((long) (Math.max(0, PREPARING + PROBING + SECONDS + FINISHING - time()) * 1000));
    switch (Fake.option("export", "ok")) {
      case "fail":
        if (rendered > 0.6) fail(new ReplayError(ReplayError.Code.valueOf(Fake.option("error", "FFMPEG_FAILED")), "Error while encoding: made up\nLine two of the log", 0));
        break;
      case "fallback":
        if (rendered > 0.5 && !fellBack) {
          // starts again with the software encoder
          fellBack = true;
          warnings.add(Warning.ENCODER_FELL_BACK);
          start = Fake.seconds() - PREPARING - PROBING;
        }
        break;
      case "warnings":
        if (rendered > 0.2) warnings.addAll(EnumSet.of(Warning.BLUR_UNAVAILABLE, Warning.SIMPLE_AUDIO, Warning.CLIPS_MISSING));
        if (rendered > 0.5) warnings.add(Warning.TERRAIN_INCOMPLETE);
        break;
      default:
    }
    if (time() > PREPARING + PROBING + SECONDS + FINISHING) finish();
    return true;
  }

  static File folder(EngineContext context) {
    String chosen = context.settings().exportFolder;
    return chosen.isEmpty() ? new File(context.folder(), "videos") : new File(chosen);
  }

  private void finish() {
    try {
      File folder = settings.file != null ? settings.file.getAbsoluteFile().getParentFile() : folder(context);
      Files.createDirectories(folder.toPath());
      String name = project.name.isEmpty() ? "Clip" : project.name;
      String end = "." + settings.container.name().toLowerCase(java.util.Locale.ROOT);
      File file = settings.file != null ? settings.file : new File(folder, name + end);
      for (int i = 2; file.exists() && settings.file == null; i++) file = new File(folder, name + " " + i + end);
      Files.write(file.toPath(), new byte[1024]);
      done(file);
    } catch (IOException e) {
      fail(ReplayError.of(ReplayError.Code.IO, e));
    }
  }

  private double time() {
    return Fake.seconds() - start;
  }

  private double rendered() {
    return Math.max(0, Math.min(1, (time() - PREPARING - PROBING) / SECONDS));
  }

  private Phase phase() {
    double t = time();
    return t < PREPARING ? Phase.PREPARING : t < PREPARING + PROBING ? Phase.PROBING
        : t < PREPARING + PROBING + SECONDS ? Phase.RENDERING : Phase.FINISHING;
  }

  private double timelineTime() {
    int from = project.range == null ? 0 : project.range.start;
    int length = project.range == null ? project.duration() : project.range.length();
    return from + rendered() * Math.max(0, length - 1);
  }

  @Override
  public ExportProgress status() {
    Phase phase = phase();
    boolean known = phase == Phase.RENDERING || phase == Phase.FINISHING;
    return new ExportProgress(phase, (int) (rendered() * estimate.frames), estimate.frames, Math.max(0, project.clipIndexAt((int) timelineTime())),
        project.clips.size(), phase == Phase.RENDERING ? estimate.frames / SECONDS : 0, (long) (rendered() * estimate.maxBytes * 0.7),
        !known ? "" : fellBack ? "libx264" : encoder, warnings.contains(Warning.TERRAIN_INCOMPLETE) ? 3 : 0, warnings);
  }

  @Override
  public SceneFrame preview() {
    if (state() != State.RUNNING || !settings.showPreview || phase() == Phase.PREPARING || phase() == Phase.PROBING) return SceneFrame.NONE;
    int frame = (int) (rendered() * estimate.frames);
    if (frame == shownFrame) return scene.last();
    shownFrame = frame;
    double time = timelineTime();
    int clip = project.clipIndexAt((int) time);
    double tick = FakeScene.sourceTime(project, clip, time);
    CameraPose path = FakeSession.pose(project, clip, tick);
    return scene.draw(project, time, path == null ? FakePicture.player(tick) : path, "export frame " + frame);
  }
}
