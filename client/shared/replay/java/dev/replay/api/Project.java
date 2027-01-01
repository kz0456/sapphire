package dev.replay.api;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Clips one after another with titles over them.
 *
 * <p>Timeline ticks count from 0. Changed through {@link Edits}.
 */
public final class Project extends Value {
  public final String name;
  public final List<Clip> clips;

  /**
   * The titles, sorted by start.
   */
  public final List<Title> titles;

  /**
   * The range to export, or null for the whole project.
   */
  public final Span range;

  /**
   * The next free id, which is larger than every id in the project.
   */
  public final int nextId;

  /**
   * How the picture looks, or null as long as the player has not chosen anything.
   */
  public final Style style;

  /**
   * The start of each clip, followed by the end of the last one.
   */
  private final int[] starts;

  public Project(String name, List<Clip> clips, List<Title> titles, Span range, int nextId, Style style) {
    this.name = Limits.text(name, 64);
    this.clips = Limits.list(clips);
    List<Title> sorted = new ArrayList<>(Limits.list(titles));
    sorted.sort(Comparator.comparingInt(t -> t.start));
    this.titles = Collections.unmodifiableList(sorted);
    this.range = range;
    this.style = style;
    int next = Math.max(1, nextId);
    for (Clip c : this.clips) next = Math.max(next, c.id + 1);
    for (Title t : this.titles) next = Math.max(next, t.id + 1);
    this.nextId = next;
    starts = new int[this.clips.size() + 1];
    for (int i = 0; i < this.clips.size(); i++)
      starts[i + 1] = starts[i] + this.clips.get(i).duration() - overlapAfter(i);
  }

  public static Project empty(String name) {
    return new Project(name, null, null, null, 1, null);
  }

  public Project withName(String name) {
    return new Project(name, clips, titles, range, nextId, style);
  }

  public Project withClips(List<Clip> clips) {
    return new Project(name, clips, titles, range, nextId, style);
  }

  public Project withTitles(List<Title> titles) {
    return new Project(name, clips, titles, range, nextId, style);
  }

  public Project withRange(Span range) {
    return new Project(name, clips, titles, range, nextId, style);
  }

  public Project withNextId(int nextId) {
    return new Project(name, clips, titles, range, nextId, style);
  }

  public Project withStyle(Style style) {
    return new Project(name, clips, titles, range, nextId, style);
  }

  /**
   * Returns the length in ticks, which is 0 if there are no clips.
   */
  public int duration() {
    return starts[clips.size()];
  }

  /**
   * Returns the timeline tick a clip starts at.
   */
  public int clipStart(int index) {
    return starts[index];
  }

  /**
   * Returns the ticks shared with the next clip.
   *
   * <p>This is the crossfade, but at most half of either clip. Always 0 for the last clip.
   */
  public int overlapAfter(int index) {
    if (index < 0 || index >= clips.size() - 1) return 0;
    Clip clip = clips.get(index);
    return Math.min(clip.crossfade, Math.min(clip.duration() / 2, clips.get(index + 1).duration() / 2));
  }

  /**
   * Returns the index of the last clip which has started, or -1 if the project is empty.
   *
   * <p>Inside a crossfade this is the incoming clip.
   */
  public int clipIndexAt(int tick) {
    int index = clips.isEmpty() ? -1 : 0;
    while (index + 1 < clips.size() && starts[index + 1] <= tick) index++;
    return index;
  }

  /**
   * Returns the clip with this id, or null if it is gone.
   */
  public Clip clip(int id) {
    for (Clip c : clips) if (c.id == id) return c;
    return null;
  }

  /**
   * Returns the clip with this id, or null if it is gone.
   */
  public Title title(int id) {
    for (Title t : titles) if (t.id == id) return t;
    return null;
  }

  /**
   * Returns a source tick, which is always inside the clip.
   */
  public int sourceTick(int index, double timelineTick) {
    Clip clip = clips.get(index);
    double offset = Math.floor((timelineTick - starts[index]) * clip.speed.num / clip.speed.den + 1e-6);
    return clip.start + (int) Math.max(0, Math.min(clip.end - clip.start - 1, offset));
  }

  /**
   * Returns a timeline tick, which is always inside the clip or at its end.
   */
  public double timelineTick(int index, int sourceTick) {
    Clip clip = clips.get(index);
    double offset = (double) (sourceTick - clip.start) * clip.speed.den / clip.speed.num;
    return starts[index] + Math.max(0, Math.min(clip.duration(), offset));
  }

  @Override
  Object[] values() {
    return new Object[] {name, clips, titles, range, nextId, style};
  }
}
