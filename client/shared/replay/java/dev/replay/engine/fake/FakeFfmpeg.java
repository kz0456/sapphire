package dev.replay.engine.fake;

import dev.replay.api.FfmpegSetup;
import dev.replay.api.Job;
import dev.replay.api.ReplayError;
import dev.replay.engine.EngineContext;
import dev.replay.engine.WorkJob;
import java.io.File;

public final class FakeFfmpeg implements FfmpegSetup {
  private static final Offer OFFER = new Offer("https://example.org/ffmpeg.zip",
      "0000000000000000000000000000000000000000000000000000000000000000", "GPL", "BtbN", 195_110_184);

  private final EngineContext context;
  private State state = State.UNKNOWN;
  private boolean installed = !Fake.is("ffmpeg", "missing");

  public FakeFfmpeg(EngineContext context) {
    this.context = context;
  }

  @Override
  public State state() {
    return state;
  }

  @Override
  public String version() {
    return state == State.FOUND ? "9.0.2" : null;
  }

  @Override
  public File path() {
    return state == State.FOUND ? new File(context.folder(), "tools/ffmpeg.exe") : null;
  }

  @Override
  public Job<Boolean> search() {
    return Fake.timed(context, Fake.is("ffmpeg", "slow") ? 4 : 0.5, () -> {
      if (!context.settings().ffmpegPath.isEmpty()) installed = true;
      state = installed ? State.FOUND : State.MISSING;
      return installed;
    });
  }

  @Override
  public Offer offer() {
    return OFFER;
  }

  @Override
  public Job<File> download(Offer accepted) {
    if (state == State.DOWNLOADING) return context.failed(ReplayError.of(ReplayError.Code.BUSY));
    if (!OFFER.equals(accepted)) return context.failed(ReplayError.of(ReplayError.Code.DOWNLOAD_FAILED));
    state = State.DOWNLOADING;
    WorkJob<File> job = context.job();
    job.onCancel(() -> state = State.MISSING);
    String how = Fake.option("download", "ok");
    Fake.run(context, job, how.equals("fail") ? 3 : 8, () -> {
      if (how.equals("ok")) {
        installed = true;
        state = State.FOUND;
        job.done(path());
      } else {
        state = State.MISSING;
        job.fail(new ReplayError(how.equals("hash") ? ReplayError.Code.HASH_MISMATCH : ReplayError.Code.DOWNLOAD_FAILED,
            "made up", 0));
      }
    });
    return job;
  }
}
