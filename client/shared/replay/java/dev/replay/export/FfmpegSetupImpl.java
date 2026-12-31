package dev.replay.export;

import dev.replay.api.FfmpegSetup;
import dev.replay.api.Job;
import dev.replay.api.ReplayError;
import dev.replay.engine.EngineContext;
import dev.replay.engine.EngineImpl;
import dev.replay.engine.WorkJob;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executor;

/**
 * Finds the player's ffmpeg, or downloads one after they agreed.
 */
final class FfmpegSetupImpl implements FfmpegSetup {
  private static final String BUILD = "ffmpeg-n9.0.2-39-g7adfbe40dc-win64-gpl-9.0";
  static final Offer WINDOWS = new Offer(
      "https://github.com/BtbN/FFmpeg-Builds/releases/download/autobuild-2026-10-31-12-59/" + BUILD + ".zip",
      "693f3e224bc184b40524a62ca47526cfebaf2504414021b92fe75f677ad868b9", "GPL-3.0", "BtbN on GitHub", 195_110_184);

  private static final String PROGRAM = windows() ? "ffmpeg.exe" : "ffmpeg";

  private final EngineContext context;
  private final Executor threads;
  private volatile Ffmpeg found;
  private volatile Encoders encoders;
  private volatile State state = State.UNKNOWN;
  private volatile boolean stale;

  /**
   * Held for seconds, so this must never be locked on the client thread.
   */
  private final Object looking = new Object();
  private WorkJob<File> download;

  FfmpegSetupImpl(EngineContext context, Executor threads) {
    this.context = context;
    this.threads = threads;
  }

  @Override
  public State state() {
    return state;
  }

  @Override
  public String version() {
    Ffmpeg f = found;
    return f == null ? null : f.version;
  }

  @Override
  public File path() {
    Ffmpeg f = found;
    return f == null ? null : f.file;
  }

  /**
   * Forget the current one after the user chose another, so it is searched again when needed.
   */
  void forget() {
    stale = true;
    found = null;
    encoders = null;
    if (state != State.DOWNLOADING) state = State.UNKNOWN;
  }

  /**
   * Returns ffmpeg, searching for it if that was not done yet. Null if there is none.
   *
   * <p>Must not be called on the client thread.
   */
  Ffmpeg get() {
    synchronized (looking) {
      if (found == null && state != State.DOWNLOADING) look();
      return found;
    }
  }

  /**
   * Returns the encoders, or null if there is no ffmpeg.
   *
   * <p>Must not be called on the client thread.
   */
  Encoders encoders() {
    synchronized (looking) {
      Ffmpeg f = get();
      Encoders e = encoders;
      if (f != null && (e == null || e.ffmpeg != f)) encoders = e = new Encoders(f);
      return f == null ? null : e;
    }
  }

  private void look() {
    Ffmpeg f;
    do {
      stale = false;
      f = null;
      for (File file : places()) if ((f = Ffmpeg.check(file)) != null) break;
    } while (stale);
    if (f == null || found == null || !found.file.equals(f.file)) encoders = null;
    found = f;
    state = f == null ? State.MISSING : State.FOUND;
  }

  private List<File> places() {
    List<File> places = new ArrayList<>();
    String chosen = context.settings().ffmpegPath.trim();
    if (!chosen.isEmpty()) {
      File file = new File(chosen);
      if (!file.isAbsolute()) file = new File(context.folder().getAbsoluteFile().getParentFile(), chosen);
      places.add(file);
      places.add(new File(file, PROGRAM));
      places.add(new File(file, "bin/" + PROGRAM));
    }
    String path = System.getenv("PATH");
    if (path != null)
      for (String entry : path.split(File.pathSeparator)) {
        File folder = new File(entry.replace("\"", "").trim());
        // a relative entry would depend on the folder the game runs in
        if (folder.isAbsolute()) places.add(new File(folder, PROGRAM));
      }
    places.add(new File(FfmpegDownload.folder(context.folder(), WINDOWS), "ffmpeg.exe"));
    return places;
  }

  private static boolean windows() {
    return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows");
  }

  @Override
  public Job<Boolean> search() {
    WorkJob<Boolean> job = context.job();
    threads.execute(() -> {
      synchronized (looking) {
        if (state != State.DOWNLOADING) look();
        job.done(found != null);
      }
    });
    return job;
  }

  @Override
  public Offer offer() {
    return windows() && "amd64".equals(System.getProperty("os.arch")) ? WINDOWS : null;
  }

  @Override
  public synchronized Job<File> download(Offer accepted) {
    if (accepted == null || !accepted.equals(offer()))
      return context.failed(new ReplayError(ReplayError.Code.DOWNLOAD_FAILED, "Not what was offered", 0));
    if (download != null && download.state() == Job.State.RUNNING) return download;
    WorkJob<File> job = download = context.job();
    State before = state;
    state = State.DOWNLOADING;
    threads.execute(() -> {
      ReplayError error = null;
      File file = null;
      try {
        file = new FfmpegDownload(accepted, context.folder(), job).run();
      } catch (FfmpegDownload.Failed e) {
        error = e.error;
      } catch (Exception e) {
        error = ReplayError.of(ReplayError.Code.DOWNLOAD_FAILED, e);
      }
      synchronized (looking) {
        state = before;
        if (file != null) look();
      }
      if (error != null) {
        EngineImpl.LOG.warn("ffmpeg was not downloaded: {}", error);
        job.fail(error);
      } else {
        job.done(file);
      }
    });
    return job;
  }
}
