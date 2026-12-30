package dev.replay.engine.fake;

import dev.replay.api.EncoderInfo;
import dev.replay.api.ExportEstimate;
import dev.replay.api.ExportJob;
import dev.replay.api.ExportSettings;
import dev.replay.api.ExportSettings.Codec;
import dev.replay.api.ExportSettings.Colour;
import dev.replay.api.Exporter;
import dev.replay.api.FfmpegSetup;
import dev.replay.api.Job;
import dev.replay.api.Project;
import dev.replay.api.ReplayError;
import dev.replay.api.ReplayError.Code;
import dev.replay.api.TitlePainter;
import dev.replay.engine.EngineContext;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

public final class FakeExporter implements Exporter {
  private static final Set<Colour> BASIC = EnumSet.of(Colour.YUV420), TEN = EnumSet.of(Colour.YUV420, Colour.YUV420_10),
      ALL = EnumSet.allOf(Colour.class);
  private static final List<EncoderInfo> ENCODERS = Arrays.asList(
      new EncoderInfo("h264_nvenc", Codec.H264, true, true, 4096, 480, EnumSet.of(Colour.YUV420, Colour.YUV444)),
      new EncoderInfo("hevc_nvenc", Codec.HEVC, true, true, 8192, 480, EnumSet.of(Colour.YUV420, Colour.YUV420_10, Colour.YUV444)),
      new EncoderInfo("av1_nvenc", Codec.AV1, true, false, 8192, 480, TEN),
      new EncoderInfo("h264_amf", Codec.H264, true, false, 4096, 240, BASIC),
      new EncoderInfo("libx264", Codec.H264, false, true, 16384, 240, ALL),
      new EncoderInfo("libx265", Codec.HEVC, false, true, 8192, 60, ALL),
      new EncoderInfo("libsvtav1", Codec.AV1, false, true, 8192, 120, TEN),
      new EncoderInfo("libvpx-vp9", Codec.VP9, false, true, 16384, 60, ALL),
      new EncoderInfo("prores_ks", Codec.PRORES, false, true, 16384, 120, EnumSet.of(Colour.YUV422_10, Colour.YUV444_10)),
      new EncoderInfo("ffv1", Codec.FFV1, false, true, 16384, 120, ALL));

  private final EngineContext context;
  private final FakeFfmpeg ffmpeg;
  private FakeExport running;

  public FakeExporter(EngineContext context, FakeFfmpeg ffmpeg) {
    this.context = context;
    this.ffmpeg = ffmpeg;
  }

  @Override
  public Job<List<EncoderInfo>> encoders() {
    if (ffmpeg.state() != FfmpegSetup.State.FOUND) return context.failed(ReplayError.of(Code.FFMPEG_MISSING));
    return Fake.timed(context, 0.6, () -> ENCODERS);
  }

  private static EncoderInfo encoder(ExportSettings s) {
    for (EncoderInfo e : ENCODERS)
      if (e.works && e.codec == s.codec && e.colours.contains(s.colour) && (s.encoder.isEmpty() || s.encoder.equals(e.name))) return e;
    return null;
  }

  @Override
  public ExportEstimate estimate(Project p, ExportSettings s) {
    int ticks = p.range == null ? p.duration() : p.range.length();
    int frames = (int) Math.max(1, ticks * s.fps() / 20);
    double bits = s.codec.canTargetSize() ? new double[] {0.04, 0.07, 0.12, 0.25}[s.quality.ordinal()] : 2;
    long video = (long) (s.width * (double) s.height * frames * bits / 8);
    long most = s.targetBytes > 0 && s.codec.canTargetSize() ? Math.min(s.targetBytes, video * 2) : video * 2;
    long free = Fake.is("export", "disk") ? 300_000_000L : 91_000_000_000L;
    ReplayError problem = p.clips.isEmpty() || ticks <= 0 ? ReplayError.of(Code.PROJECT_EMPTY)
        : ffmpeg.state() == FfmpegSetup.State.MISSING ? ReplayError.of(Code.FFMPEG_MISSING)
        : !s.codec.fits(s.container) || s.targetBytes > 0 && !s.codec.canTargetSize() ? ReplayError.of(Code.FORMAT_UNSUPPORTED)
        : encoder(s) == null ? ReplayError.of(Code.NO_ENCODER)
        : s.width > encoder(s).maxWidth ? ReplayError.of(Code.SIZE_UNSUPPORTED)
        : free < most * 2 + 1_000_000_000L ? new ReplayError(Code.DISK_LOW, "", most * 2 + 1_000_000_000L) : null;
    return new ExportEstimate(most / 3, most, most * 2, free, (long) FakeExport.SECONDS, frames, problem);
  }

  @Override
  public ExportJob start(Project p, ExportSettings s, TitlePainter painter) {
    ExportEstimate estimate = estimate(p, s);
    ReplayError problem = running() != null ? ReplayError.of(Code.BUSY) : estimate.problem;
    if (problem == null && ffmpeg.state() != FfmpegSetup.State.FOUND) problem = ReplayError.of(Code.FFMPEG_MISSING);
    if (problem == null && Fake.is("export", "noencoder")) problem = ReplayError.of(Code.NO_ENCODER);
    FakeExport job = new FakeExport(context, p, s, estimate, problem == null ? encoder(s).name : "");
    if (problem != null) job.fail(problem);
    else running = job;
    return job;
  }

  @Override
  public java.io.File folder() {
    return FakeExport.folder(context);
  }

  @Override
  public ExportJob running() {
    if (running != null && running.state() != Job.State.RUNNING) running = null;
    return running;
  }
}
