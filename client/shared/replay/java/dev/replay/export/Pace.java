package dev.replay.export;

import dev.replay.api.ExportSettings;
import java.util.ArrayDeque;

/**
 * Measures how fast an export is.
 *
 * <p>Uses the pictures of the last 20 seconds and measures the starts of clips separately.
 */
final class Pace {
  private static final long WINDOW = 20_000_000_000L;

  /**
   * The seconds per million drawn pixels in the last finished export, or 0 if there was none.
   */
  private static volatile double secondsPerMegapixel;

  private final long started = System.nanoTime();

  /**
   * The times of the frames, on a clock that stands still while a clip starts.
   */
  private final ArrayDeque<Long> frames = new ArrayDeque<>();
  private long waited;
  private long waitStart;
  private int clips;
  private int all;
  private long samples;

  long started() {
    return started;
  }

  synchronized void clipStarts() {
    waitStart = System.nanoTime();
  }

  synchronized void clipReady() {
    waited += System.nanoTime() - waitStart;
    waitStart = 0;
    clips++;
  }

  private long clock() {
    return (waitStart == 0 ? System.nanoTime() : waitStart) - waited;
  }

  /**
   * Count a finished picture.
   *
   * @param drawn How often the world was drawn for it.
   */
  synchronized void frame(int drawn) {
    long now = clock();
    all++;
    samples += drawn;
    frames.add(now);
    while (now - frames.peekFirst() > WINDOW) frames.remove();
  }

  synchronized double framesPerSecond() {
    if (frames.size() < 2) return 0;
    return (frames.size() - 1) * 1e9 / Math.max(1, clock() - frames.peekFirst());
  }

  synchronized long millisLeft(int framesLeft, int clipsLeft) {
    double rate = framesPerSecond();
    if (rate <= 0 || all < 10) return -1;
    return (long) (framesLeft / rate * 1000 + Math.max(0, clipsLeft) * (waited / Math.max(1, clips)) / 1e6);
  }

  private static double pixels(ExportSettings s, double samples) {
    return (double) s.width * s.height * (s.supersample ? 4 : 1) * samples / 1e6;
  }

  synchronized void remember(ExportSettings s) {
    double rate = framesPerSecond();
    if (rate > 0) secondsPerMegapixel = 1 / rate / pixels(s, (double) samples / all);
  }

  /**
   * Returns the estimated duration, or -1 if nothing was exported yet.
   */
  static long secondsFor(ExportSettings s, int frames, int clips) {
    double each = secondsPerMegapixel;
    return each == 0 ? -1 : Math.round(each * pixels(s, s.drawn()) * frames + clips);
  }
}
