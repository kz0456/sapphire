package dev.replay.ui;

import com.sun.jna.Platform;
import dev.sapphire.text.T;
import dev.replay.api.EngineSettings;
import dev.replay.api.ExportJob;
import dev.replay.api.ExportProgress;
import dev.replay.api.ExportSettings;
import dev.replay.api.FfmpegSetup;
import dev.replay.api.Job;
import dev.replay.api.Project;
import dev.replay.api.ReplayError;
import dev.replay.api.Replays;
import dev.replay.ui.kit.ClipsScreen;
import dev.replay.ui.kit.Dialog;
import dev.replay.ui.kit.Menu;
import dev.replay.ui.kit.Ui;
import java.io.File;
import java.util.Collections;
import java.util.Set;

/**
 * One export from the click to the finished file.
 *
 * <p>Downloads ffmpeg on the way if it is missing.
 */
final class Exporting {
  enum Stage { IDLE, LOOKING, DOWNLOADING, RUNNING, DONE, FAILED }

  private final ClipsScreen screen;
  private Project project;
  private ExportSettings settings;
  private Job<File> download;
  private ExportJob job;
  private Dialog stopping;
  Stage stage = Stage.IDLE;
  ReplayError error;
  File file;
  long bytes;
  Set<ExportProgress.Warning> warnings = Collections.emptySet();

  /**
   * Whether the file was copied, where 0 is not at all, 1 is in progress and 2 is done.
   */
  int copied;

  Exporting(ClipsScreen screen) {
    this.screen = screen;
  }

  boolean busy() {
    return stage == Stage.LOOKING || stage == Stage.DOWNLOADING || stage == Stage.RUNNING;
  }

  void start(Project what, ExportSettings how) {
    if (busy()) return;
    project = what;
    settings = how;
    file = null;
    error = null;
    copied = 0;
    warnings = Collections.emptySet();
    withFfmpeg(this::run);
  }

  /**
   * Find ffmpeg or ask to download it, then run {@code then}.
   */
  void withFfmpeg(Runnable then) {
    FfmpegSetup ffmpeg = Replays.engine().ffmpeg();
    if (ffmpeg.state() == FfmpegSetup.State.FOUND) {
      then.run();
      return;
    }
    if (ffmpeg.state() == FfmpegSetup.State.MISSING) {
      consent(then);
      return;
    }
    stage = Stage.LOOKING;
    ffmpeg.search().onEnd(search -> {
      if (stage != Stage.LOOKING) return;
      stage = Stage.IDLE;
      if (Boolean.TRUE.equals(search.result())) then.run();
      else consent(then);
    });
  }

  private void consent(Runnable then) {
    stage = Stage.IDLE;
    FfmpegSetup.Offer offer = Replays.engine().ffmpeg().offer();
    String text = offer == null ? "Making videos needs ffmpeg, a free program. Choose the one on your PC."
        : T.f("Making videos needs ffmpeg (%s, from %s, %s). Download it once?", Words.bytes(offer.bytes), offer.publisher, offer.licence);
    Dialog ask = new Dialog(screen, "ffmpeg is missing", text).wide(300).answer("Cancel", Ui.RAISED, null)
        .answer("Choose my own", Ui.RAISED, () -> choose(then));
    if (offer != null) ask.answer("Download", Ui.PRIMARY, () -> fetch(offer, then));
    screen.ask(ask);
  }

  private void fetch(FfmpegSetup.Offer offer, Runnable then) {
    stage = Stage.DOWNLOADING;
    download = Replays.engine().ffmpeg().download(offer);
    download.onEnd(done -> {
      if (download != done) return;
      answered();
      download = null;
      stage = Stage.IDLE;
      if (done.error() != null) fail(done.error());
      else if (done.state() == Job.State.DONE) then.run();
    });
  }

  /**
   * Let the player choose their own ffmpeg.
   *
   * @param then Invoked if it works.
   */
  void choose(Runnable then) {
    Desktop.pickFile(T.t("Choose ffmpeg"), Platform.isWindows() ? "ffmpeg|ffmpeg*.exe|" + T.t("Programs") + "|*.exe" : "ffmpeg|ffmpeg*", null, picked -> {
      if (picked == null) return;
      EngineSettings s = Replays.engine().settings();
      Replays.engine().settings(s.withFfmpegPath(picked.getAbsolutePath()));
      stage = Stage.LOOKING;
      Replays.engine().ffmpeg().search().onEnd(search -> {
        if (stage != Stage.LOOKING) return;
        stage = Stage.IDLE;
        if (Boolean.TRUE.equals(search.result())) then.run();
        else {
          Replays.engine().settings(Replays.engine().settings().withFfmpegPath(s.ffmpegPath));
          screen.warn("That file is not a working ffmpeg");
        }
      });
    });
  }

  private void run() {
    ExportJob started = Replays.engine().exporter().start(project, settings, Titles.PAINTER);
    job = started;
    stage = Stage.RUNNING;
    started.onEnd(done -> {
      if (job != started) return;
      answered();
      warnings = started.status() == null ? Collections.emptySet() : started.status().warnings;
      if (done.state() == Job.State.DONE) {
        file = done.result();
        bytes = file == null ? 0 : file.length();
        stage = Stage.DONE;
      } else if (done.error() != null) fail(done.error());
      else stage = Stage.IDLE;
      job = null;
    });
  }

  private void fail(ReplayError why) {
    error = why;
    stage = Stage.FAILED;
  }

  void again() {
    if (stage != Stage.FAILED) return;
    stage = Stage.IDLE;
    start(project, settings);
  }

  /**
   * Ask before stopping the export.
   *
   * <p>The question closes if the video is finished in the meantime.
   */
  void askToStop(Runnable then) {
    boolean loading = stage == Stage.DOWNLOADING;
    stopping = new Dialog(screen, loading ? "Stop the download?" : "Stop the export?", loading ? "ffmpeg is needed to make videos." : "The video is not finished yet.")
        .answer("Go on", Ui.RAISED, null).answer("Stop", Ui.DANGEROUS, () -> {
          cancel();
          if (then != null) then.run();
        });
    screen.ask(stopping);
  }

  private void answered() {
    if (stopping != null && screen.dialog() == stopping) screen.closeDialog();
    stopping = null;
  }

  void cancel() {
    ExportJob running = job;
    Job<File> loading = download;
    job = null;
    download = null;
    stage = Stage.IDLE;
    if (running != null) running.cancel();
    if (loading != null) loading.cancel();
  }

  /**
   * Return to the initial state after an export finished or failed.
   */
  void clear() {
    if (!busy()) stage = Stage.IDLE;
  }

  void copy() {
    if (file == null || copied == 1) return;
    copied = 1;
    Desktop.copy(file, ok -> {
      copied = ok ? 2 : 0;
      if (ok) screen.say("Copied. Paste it into a chat with Ctrl+V");
      else screen.warn("Could not copy the file");
    });
  }

  void show() {
    Desktop.show(file);
  }

  /**
   * Create the menu for the folder of finished videos.
   */
  static Menu folderMenu(ClipsScreen screen) {
    File folder = Replays.engine().exporter().folder();
    Menu menu = new Menu(screen).item("Choose a folder", "folder", null, true, () -> Desktop.pickFolder(T.t("Save videos in"), folder, picked -> {
      if (picked != null) into(picked.getAbsolutePath());
    })).item("Open the folder", "eye", null, true, () -> Desktop.open(folder));
    if (!Replays.engine().settings().exportFolder.isEmpty()) menu.item("Use the usual folder", "rotate-ccw", null, true, () -> into(""));
    return menu;
  }

  private static void into(String folder) {
    Replays.engine().settings(Replays.engine().settings().withExportFolder(folder));
  }

  /**
   * Returns the running job, or null.
   */
  ExportJob job() {
    return job;
  }

  Project project() {
    return project;
  }

  ExportSettings settings() {
    return settings;
  }

  /**
   * Returns the progress from 0 to 1, or -1 while it is unknown.
   */
  float progress() {
    if (stage == Stage.DOWNLOADING && download != null) return (float) download.progress();
    return stage == Stage.RUNNING && job != null ? (float) job.progress() : -1;
  }

  String doing() {
    switch (stage) {
      case LOOKING: return T.t("Looking for ffmpeg");
      case DOWNLOADING: return T.t("Downloading ffmpeg");
      case DONE: return file == null ? T.t("Video saved") : T.f("Saved in %s", Words.folder(file.getAbsoluteFile().getParentFile()));
      case FAILED: return error == null ? T.t("Not exported") : Words.error(error);
      case RUNNING:
        ExportProgress.Phase phase = job == null || job.status() == null ? ExportProgress.Phase.PREPARING : job.status().phase;
        return T.t(phase == ExportProgress.Phase.RENDERING ? "Exporting" : phase == ExportProgress.Phase.FINISHING ? "Finishing the file"
            : phase == ExportProgress.Phase.PROBING ? "Testing the encoder" : "Preparing");
      default: return "";
    }
  }

  /**
   * Returns the remaining time such as "1:20 left", or an empty string while it is unknown.
   */
  String left() {
    Job<?> now = stage == Stage.DOWNLOADING ? download : stage == Stage.RUNNING ? job : null;
    long eta = now == null ? -1 : now.etaMillis();
    return eta < 0 ? "" : T.f("%s left", Words.left(eta));
  }
}
