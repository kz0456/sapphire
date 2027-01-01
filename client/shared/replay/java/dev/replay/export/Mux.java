package dev.replay.export;

import dev.replay.api.ExportSettings;
import dev.replay.api.ExportSettings.Codec;
import dev.replay.api.ExportSettings.Container;
import dev.replay.api.ReplayError;
import dev.replay.api.ReplayError.Code;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleConsumer;

/**
 * Combines picture and sound into the finished file, and makes it smaller again if it is over its limit.
 *
 * <p>Must be used from a worker.
 */
final class Mux {
  private static final int TRIES = 4;

  private final Ffmpeg ffmpeg;
  private final ExportSettings settings;
  private final Timeline timeline;
  private final File folder;
  private final BooleanSupplier stop;

  Mux(Ffmpeg ffmpeg, ExportSettings settings, Timeline timeline, File folder, BooleanSupplier stop) {
    this.ffmpeg = ffmpeg;
    this.settings = settings;
    this.timeline = timeline;
    this.folder = folder;
    this.stop = stop;
  }

  void write(File video, Encoder encoder, long bitRate, File target, DoubleConsumer progress) throws IOException, Encoders.Refused {
    File from = video;
    long lastRate = 0, lastLength = 0;
    for (int i = 1;; i++) {
      join(from, target, progress);
      long size = target.length();
      if (stop.getAsBoolean() || settings.targetBytes <= 0 || size <= settings.targetBytes) return;
      if (i == TRIES) throw new Encoders.Refused(new ReplayError(Code.LIMIT_TOO_SMALL, "", size));
      // the picture may use what the rest leaves over
      long rest = size - from.length();
      double share = Math.max(0.05, (double) (settings.targetBytes - rest) / from.length());
      // encoders overshoot more the tighter it gets, VP9 most of all. the last two files show how much a reduction
      // really helps.
      double follows = lastRate <= bitRate ? 1 : Math.log((double) lastLength / from.length()) / Math.log((double) lastRate / bitRate);
      lastRate = bitRate;
      lastLength = from.length();
      bitRate = Math.max(40_000, (long) (Math.min(bitRate, from.length() * 8 / SizePlan.seconds(timeline, settings))
          * Math.pow(share * 0.94, 1 / Math.max(0.2, Math.min(1, follows)))));
      File smaller = new File(folder, "smaller-" + i + encoder.videoSuffix());
      List<String> a = new ArrayList<>(Arrays.asList("-loglevel", "error", "-i", video.getPath()));
      a.addAll(encoder.arguments(settings, bitRate));
      Collections.addAll(a, "-y", smaller.getPath());
      run(a, progress);
      if (from != video) Trash.delete(from);
      from = smaller;
    }
  }

  private void join(File video, File target, DoubleConsumer progress) throws IOException {
    File sound = new File(folder, "sound.f32"), microphone = new File(folder, "microphone.f32");
    boolean hasSound = settings.sound && sound.length() > 0, hasVoice = hasSound && microphone.length() > 0;
    List<String> a = new ArrayList<>(Arrays.asList("-loglevel", "error", "-i", video.getPath()));
    if (hasSound) Collections.addAll(a, "-f", "f32le", "-ar", "48000", "-ac", "2", "-i", sound.getPath());
    if (hasVoice) {
      Collections.addAll(a, "-f", "f32le", "-ar", "48000", "-ac", "2", "-i", microphone.getPath(), "-filter_complex",
          "[1:a][2:a]amix=inputs=2:normalize=0:duration=first,alimiter=limit=0.891:level=0:latency=1[mixed]");
    }
    Collections.addAll(a, "-map", "0:v:0");
    if (hasVoice) Collections.addAll(a, "-map", "1:a:0", "-map", "[mixed]", "-map", "2:a:0");
    else if (hasSound) Collections.addAll(a, "-map", "1:a:0");
    Collections.addAll(a, "-c:v", "copy");
    if (hasSound) {
      Collections.addAll(a, "-c:a", settings.container == Container.WEBM ? "libopus" : "aac", "-b:a",
          settings.audioKbps + "k");
    }
    if (hasVoice) {
      // players only play the first track, and editors put it on top
      String[] names = {"Game", "Mixed", "Microphone"};
      for (int i = 0; i < names.length; i++)
        Collections.addAll(a, "-metadata:s:a:" + i, "title=" + names[i], "-metadata:s:a:" + i,
            "handler_name=" + names[i], "-disposition:a:" + i, i == 0 ? "default" : "0");
    }
    boolean mp4 = settings.container == Container.MP4 || settings.container == Container.MOV;
    if (mp4 && settings.codec == Codec.HEVC) Collections.addAll(a, "-tag:v", "hvc1");
    if (mp4) Collections.addAll(a, "-movflags", "+faststart");
    Collections.addAll(a, "-map_metadata", "-1", "-f", muxer(), "-y", target.getPath());
    run(a, progress);
  }

  private String muxer() {
    switch (settings.container) {
      case MKV: return "matroska";
      case MOV: return "mov";
      case WEBM: return "webm";
      default: return "mp4";
    }
  }

  private void run(List<String> arguments, DoubleConsumer progress) throws IOException {
    List<String> a = new ArrayList<>(Arrays.asList("-nostats", "-progress", "pipe:1"));
    a.addAll(arguments);
    double all = Math.max(1, SizePlan.seconds(timeline, settings) * 1e6);
    Ffmpeg.Result result = ffmpeg.run(a, 0, stop, line -> {
      if (!line.startsWith("out_time_us=")) return;
      try {
        progress.accept(Math.max(0, Math.min(1, Long.parseLong(line.substring(12)) / all)));
      } catch (NumberFormatException e) {
        // this is N/A at the start
      }
    });
    if (!result.ok() && !stop.getAsBoolean()) throw new IOException("ffmpeg: exit code " + result.exit + ": " + result.err);
  }
}
