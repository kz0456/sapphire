package dev.replay.sound;

import dev.replay.api.Clip;
import dev.replay.api.Project;
import java.util.Objects;

/**
 * Where the clips of an export are in its sound, in samples from the start of the video.
 */
final class Film {
  static final int TICK = Mixer.RATE / 20;
  private static final int RAMP = Mixer.RATE / 200;

  final Project project;
  final long length;

  /**
   * The timeline tick of sample 0.
   */
  private final int from;

  Film(Project project, long length) {
    this.project = project;
    this.length = length;
    from = project.range == null ? 0 : Math.max(0, Math.min(project.range.start, project.duration() - 1));
  }

  /**
   * Whether a clip goes on where the one before it ends, in which case the world and its sounds simply run on.
   *
   * <p>This is not the case with other resource packs, as what is still playing has another sound there.
   */
  static boolean goesOn(Project project, int clip) {
    if (clip <= 0 || clip >= project.clips.size() || project.overlapAfter(clip - 1) > 0) return false;
    Clip before = project.clips.get(clip - 1), now = project.clips.get(clip);
    return before.source.equals(now.source) && before.end == now.start && Objects.equals(before.packs, now.packs);
  }

  long start(int clip) {
    return (long) (project.clipStart(clip) - from) * TICK;
  }

  long end(int clip) {
    return start(clip) + (long) project.clips.get(clip).duration() * TICK;
  }

  /**
   * Returns the sample of a source tick.
   *
   * <p>What was before the clip counts in real time.
   */
  long at(int index, double tick) {
    Clip clip = project.clips.get(index);
    double ticks = tick - clip.start;
    if (ticks > 0) ticks = ticks * clip.speed.den / clip.speed.num;
    return start(index) + Math.round(ticks * TICK);
  }

  /**
   * Returns the clip of a run that is heard at a sample.
   */
  int clipAt(int first, int last, long sample) {
    int clip = first;
    while (clip < last && sample >= start(clip + 1)) clip++;
    return clip;
  }

  private float inside(int index, long sample) {
    Clip clip = project.clips.get(index);
    long at = sample - start(index), left = end(index) - sample;
    if (at < 0 || left <= 0) return 0;
    double light = clip.volume;
    if (clip.fadeIn > 0) light *= Math.min(1, (double) at / (clip.fadeIn * TICK));
    if (clip.fadeOut > 0) light *= Math.min(1, (double) left / (clip.fadeOut * TICK));
    int before = project.overlapAfter(index - 1) * TICK, after = project.overlapAfter(index) * TICK;
    if (at < before) light *= Math.sin(Math.PI / 2 * at / before);
    if (left < after) light *= Math.sin(Math.PI / 2 * left / after);
    return (float) light;
  }

  /**
   * Returns the volume of a run of clips with its fades and crossfades, and without a crack where it is cut off.
   */
  float volume(int first, int last, long sample) {
    int clip = clipAt(first, last, sample);
    float volume = inside(clip, sample);
    if (clip > first && sample - start(clip) < RAMP) {
      float before = inside(clip - 1, end(clip - 1) - 1), share = (float) (sample - start(clip)) / RAMP;
      volume = before * (1 - share) + volume * share;
    }
    long left = Math.min(length, end(last)) - sample;
    if (left < RAMP) volume *= Math.max(0, (float) left / RAMP);
    return volume;
  }
}
