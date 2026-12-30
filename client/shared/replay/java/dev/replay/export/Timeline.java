package dev.replay.export;

import dev.replay.api.Clip;
import dev.replay.api.Project;

/**
 * Calculates which frame shows what.
 *
 * <p>Every time is calculated from the number of the frame, so errors do not add up.
 */
final class Timeline {
  static final int SAMPLE_RATE = 48000;

  final Project project;

  /**
   * The timeline tick of the first frame.
   */
  final int from;
  final int frames;
  private final long num;
  private final long den;

  Timeline(Project project, int fpsNum, int fpsDen) {
    this.project = project;
    num = fpsNum;
    den = fpsDen;
    int end = project.duration();
    from = project.range == null ? 0 : Math.max(0, Math.min(project.range.start, end - 1));
    int to = project.range == null ? end : Math.max(from + 1, Math.min(project.range.end, end));
    frames = (int) Math.max(1, Math.min(Integer.MAX_VALUE, (to - from) * num / (20 * den)));
  }

  /**
   * Returns the timeline tick of a frame.
   */
  double tick(long frame) {
    return from + (double) (frame * 20 * den) / num;
  }

  /**
   * Returns the ticks from one frame to the next.
   */
  double step() {
    return 20.0 * den / num;
  }

  /**
   * Returns the first frame at or after a timeline tick.
   */
  private int frameAt(int tick) {
    long ticks = (tick - from) * num;
    return (int) Math.max(0, Math.min(frames, (ticks + 20 * den - 1) / (20 * den)));
  }

  /**
   * Returns the first frame a clip is visible in.
   */
  int first(int clip) {
    return clip == 0 ? 0 : frameAt(project.clipStart(clip));
  }

  /**
   * Returns the frame after the last one a clip is visible in.
   *
   * <p>If this is not larger than {@link #first}, the clip is not in the video.
   */
  int last(int clip) {
    if (clip == project.clips.size() - 1) return frames;
    return frameAt(project.clipStart(clip) + project.clips.get(clip).duration());
  }

  /**
   * Returns the frame from which on a clip is under the start of the next one.
   */
  int overlap(int clip) {
    return clip == project.clips.size() - 1 ? frames : Math.min(last(clip), first(clip + 1));
  }

  /**
   * Returns the place in the clip's recording in source ticks.
   */
  double source(int index, double tick) {
    Clip clip = project.clips.get(index);
    return clip.start + (tick - project.clipStart(index)) * clip.speed.num / clip.speed.den;
  }

  /**
   * Returns the first sound sample of a frame.
   *
   * <p>The amount of frames gives the length of the sound.
   */
  long sample(long frame) {
    return frame * SAMPLE_RATE * den / num;
  }
}
