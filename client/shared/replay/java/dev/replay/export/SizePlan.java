package dev.replay.export;

import dev.replay.api.ExportSettings;
import dev.replay.api.ExportSettings.Codec;
import dev.replay.api.ExportSettings.Rate;
import dev.replay.api.Project;

/**
 * Calculates how large an export gets, and which bit rate keeps it under a limit.
 */
final class SizePlan {
  private static final long LOWEST_BIT_RATE = 100_000;

  /**
   * The share of the limit to use.
   *
   * <p>The rest is for the file's own tables and for encoders which overshoot.
   */
  private static final double SHARE = 0.93;

  private SizePlan() {}

  static double seconds(Timeline timeline, ExportSettings s) {
    return timeline.frames / s.fps();
  }

  /**
   * Returns the bit rate of the video, or 0 to go by quality.
   */
  static long bitRate(Timeline timeline, ExportSettings s, int soundStreams) {
    if (s.targetBytes <= 0) return set(s) ? s.kbps * 1000L : 0;
    double all = s.targetBytes * 8.0 * SHARE / seconds(timeline, s);
    return Math.max(LOWEST_BIT_RATE, (long) (all - soundBits(s, soundStreams)));
  }

  /**
   * Whether the player set the bit rate.
   */
  private static boolean set(ExportSettings s) {
    return (s.rate == Rate.VBR || s.rate == Rate.CBR) && s.codec.canTargetSize();
  }

  /**
   * Returns the smallest limit which can be kept.
   *
   * <p>Below this the picture would be a smear, and encoders do not get any smaller.
   */
  static long smallest(Timeline timeline, ExportSettings s) {
    return (long) ((LOWEST_BIT_RATE + soundBits(s, 1)) * seconds(timeline, s) / 8 / SHARE) + 1;
  }

  static double soundBits(ExportSettings s, int streams) {
    return s.sound ? s.audioKbps * 1000.0 * streams : 0;
  }

  /**
   * Returns the bits per pixel of a calm and of a wild scene at 60 FPS.
   */
  private static double[] bits(ExportSettings s) {
    if (s.codec == Codec.PRORES) return new double[] {2.5, 5};
    if (s.codec == Codec.FFV1) return new double[] {5, 12};
    if (s.rate == Rate.LOSSLESS) return new double[] {2, 7};
    double high = s.codec == Codec.H264 ? 0.30 : 0.20;
    double q = s.rate == Rate.CQP ? s.customQuality - (s.codec == Codec.H264 ? 18 : s.codec == Codec.HEVC ? 20 : 27)
        : new double[] {10, 5, 0, -6}[s.quality.ordinal()];
    high *= Math.pow(2, -q / 6);
    // with more pictures per second, they differ less from each other
    high *= Math.pow(60 / s.fps(), 0.4);
    return new double[] {high / 12, high};
  }

  /**
   * Returns the smallest and the largest size of the finished file.
   */
  static long[] bytes(Timeline timeline, ExportSettings s) {
    double seconds = seconds(timeline, s);
    double sound = soundBits(s, 1) * seconds / 8;
    if (s.targetBytes > 0) return new long[] {(long) (s.targetBytes * 0.3), s.targetBytes};
    if (set(s)) {
      double all = s.kbps * 1000.0 * seconds / 8;
      // a calm scene stays under the bit rate, but CBR fills it up
      return new long[] {(long) (all * (s.rate == Rate.CBR ? 0.97 : 0.5) + sound), (long) (all * 1.05 + sound)};
    }
    double[] bits = bits(s);
    double pixels = (double) s.width * s.height * timeline.frames / 8;
    return new long[] {(long) (bits[0] * pixels + sound), (long) (bits[1] * pixels + sound)};
  }

  /**
   * Returns the space the working files need at worst, without the finished file.
   */
  static long temporary(Timeline timeline, ExportSettings s) {
    long sound = s.sound ? timeline.sample(timeline.frames) * 8 * 2 : 0;
    Project project = timeline.project;
    long frame = (long) s.width * s.height * 4, most = 0;
    for (int i = 0; i < project.clips.size(); i++)
      most = Math.max(most, Math.max(0, timeline.last(i) - Math.max(timeline.first(i), timeline.overlap(i))) * frame);
    return bytes(timeline, s)[1] + sound + most;
  }
}
