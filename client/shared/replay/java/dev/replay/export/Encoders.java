package dev.replay.export;

import dev.replay.api.EncoderInfo;
import dev.replay.api.ExportSettings;
import dev.replay.api.ReplayError;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Finds out which encoders work by encoding eight test pictures.
 */
final class Encoders {
  private static final long LIMIT = 30_000;

  final Ffmpeg ffmpeg;

  /**
   * The error of each test by its arguments. Empty if it worked.
   */
  private final Map<List<String>, String> tested = new ConcurrentHashMap<>();
  private volatile List<EncoderInfo> known;

  Encoders(Ffmpeg ffmpeg) {
    this.ffmpeg = ffmpeg;
  }

  /**
   * Returns what is known about the encoders of this ffmpeg, or null if they were not tested yet.
   */
  List<EncoderInfo> known() {
    return known;
  }

  /**
   * Test every encoder with a small picture, four at a time.
   *
   * <p>The callback receives the list, or null if this was stopped.
   */
  void testAll(Executor threads, BooleanSupplier stop, Consumer<Double> progress, Consumer<List<EncoderInfo>> done) {
    List<EncoderInfo> before = known;
    if (before != null) {
      done.accept(before);
      return;
    }
    List<Encoder> all = Encoder.ALL;
    EncoderInfo[] infos = new EncoderInfo[all.size()];
    AtomicInteger next = new AtomicInteger(), ended = new AtomicInteger();
    Runnable worker = () -> {
      for (int i; (i = next.getAndIncrement()) < infos.length;) {
        Encoder encoder = all.get(i);
        ExportSettings small = ExportSettings.defaults().withWidth(640).withHeight(360).withFps(30, 1)
            .withCodec(encoder.codec).withColour(encoder.firstColour());
        String error = stop.getAsBoolean() ? "" : test(encoder, small, 0, stop);
        infos[i] = encoder.info(error.isEmpty());
        int count = ended.incrementAndGet();
        progress.accept((double) count / infos.length);
        if (count < infos.length) continue;
        if (!stop.getAsBoolean()) known = Collections.unmodifiableList(Arrays.asList(infos));
        done.accept(known);
      }
    };
    for (int i = 0; i < 4; i++) threads.execute(worker);
  }

  /**
   * Run exactly what the job will run at its size.
   *
   * @return The error of ffmpeg, or an empty string if it worked.
   */
  String test(Encoder encoder, ExportSettings settings, long bitRate, BooleanSupplier stop) {
    List<String> arguments = new ArrayList<>(Arrays.asList("-loglevel", "error", "-f", "lavfi", "-i",
        "color=c=gray:s=" + settings.width + "x" + settings.height + ":r=" + settings.fpsNum + "/" + settings.fpsDen
            + ",format=bgr0", "-frames:v", "8"));
    arguments.addAll(encoder.arguments(settings, bitRate));
    Collections.addAll(arguments, "-f", "null", "-");
    String known = tested.get(arguments);
    if (known != null) return known;
    String error;
    try {
      Ffmpeg.Result result = ffmpeg.run(arguments, LIMIT, stop, null);
      error = result.ok() ? "" : result.err.isEmpty() ? "exit code " + result.exit : result.err;
    } catch (IOException e) {
      error = e.toString();
    }
    if (!stop.getAsBoolean()) tested.put(arguments, error);
    return error;
  }

  static final class Refused extends Exception {
    final ReplayError error;

    Refused(ReplayError error) {
      this.error = error;
    }
  }

  /**
   * Returns the first encoder which works with these settings.
   */
  Encoder choose(ExportSettings settings, long bitRate, boolean softwareOnly, BooleanSupplier stop) throws Refused {
    List<Encoder> candidates = Encoder.candidates(settings, softwareOnly);
    if (candidates.isEmpty()) throw new Refused(ReplayError.of(ReplayError.Code.FORMAT_UNSUPPORTED));
    String first = null;
    for (Encoder encoder : candidates) {
      String error = test(encoder, settings, bitRate, stop);
      if (error.isEmpty()) return encoder;
      if (first == null) first = encoder.name + ": " + error;
    }
    throw new Refused(new ReplayError(ReplayError.Code.NO_ENCODER, Ffmpeg.brief(first), 0));
  }
}
