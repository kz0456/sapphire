package dev.replay.api;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Edits of a project.
 *
 * <p>These are pure functions, so undo only has to keep the old object. Invalid edits return the project they were given,
 * so {@code ==} tells whether anything changed.
 *
 * <p>Titles and the range keep their place over the picture. When an edit of a clip makes a part of the timeline longer or
 * shorter or moves it, they move with it. A title keeps its length, and is removed when the whole picture under it is.
 * While dragging, always edit the project from before the drag rather than the last result.
 */
public final class Edits {
  private static final int CUT_MARGIN = 3;

  private Edits() {}

  /**
   * Add a clip, which gets the newest id.
   *
   * @param index Where to insert the clip, or -1 for the end.
   */
  public static Project addClip(Project p, int index, LibraryItem item) {
    return item == null || !item.playable() ? p : insertClips(p, index, Collections.singletonList(whole(item)));
  }

  public static Project addClip(Project p, int index, SourceDetails details, Span part) {
    if (details == null || details.item == null || !details.item.playable()) return p;
    Clip clip = whole(details.item);
    if (part != null) {
      int start = Math.max(part.start, clip.sourceStart), end = Math.min(part.end, clip.sourceEnd);
      if (start >= end) return p;
      clip = clip.withStart(start).withEnd(end);
    }
    return insertClips(p, index, Collections.singletonList(clip));
  }

  private static Clip whole(LibraryItem item) {
    return new Clip(0, item.id, item.startTick, item.endTick, item.startTick, item.endTick, Speed.NORMAL, 0, 0, 0, 1,
        null, null, PathStyle.SMOOTH, false, null, null);
  }

  /**
   * Paste copies of clips with new ids, in this order.
   *
   * @param index Where to insert the clips, or -1 for the end.
   */
  public static Project insertClips(Project p, int index, List<Clip> clips) {
    if (clips == null || index < -1 || index > p.clips.size()) return p;
    int at = index < 0 ? p.clips.size() : index;
    int id = p.nextId;
    List<Clip> next = new ArrayList<>(p.clips);
    for (Clip clip : clips) if (clip != null) next.add(at++, clip.withId(id++));
    return id == p.nextId ? p : follow(p, next, null);
  }

  public static Project moveClip(Project p, int clipId, int toIndex) {
    return moveClips(p, Collections.singletonList(clipId), toIndex);
  }

  /**
   * Move clips side by side in their old order.
   *
   * @param toIndex The index among the clips which are not moved.
   */
  public static Project moveClips(Project p, Collection<Integer> clipIds, int toIndex) {
    List<Clip> moving = new ArrayList<>(), next = new ArrayList<>();
    for (Clip clip : p.clips) (clipIds != null && clipIds.contains(clip.id) ? moving : next).add(clip);
    if (moving.isEmpty() || toIndex < 0 || toIndex > next.size()) return p;
    next.addAll(toIndex, moving);
    return next.equals(p.clips) ? p : follow(p, next, null);
  }

  /**
   * Remove clips.
   *
   * @param rippleTitles Whether titles and the range move along, instead of staying at their ticks.
   */
  public static Project removeClips(Project p, Collection<Integer> clipIds, boolean rippleTitles) {
    List<Clip> next = new ArrayList<>(p.clips);
    if (clipIds == null || !next.removeIf(c -> clipIds.contains(c.id))) return p;
    if (rippleTitles) return follow(p, next, null);
    Project cut = p.withClips(next);
    return cut.withRange(range(cut, p.range == null ? null : p.range.start, p.range == null ? null : p.range.end));
  }

  /**
   * Split a clip between two source ticks. The right part gets the new id.
   *
   * <p>This is refused at the edges of a clip.
   */
  public static Project split(Project p, int timelineTick) {
    if (timelineTick <= 0 || timelineTick >= p.duration()) return p;
    int index = p.clipIndexAt(timelineTick);
    Clip clip = p.clips.get(index);
    int at = p.sourceTick(index, timelineTick);
    if (at <= clip.start) return p;
    List<Clip> next = new ArrayList<>(p.clips);
    next.set(index, clip.withEnd(at).withFadeOut(0).withCrossfade(0));
    next.add(index + 1, clip.withId(p.nextId).withStart(at).withFadeIn(0));
    return follow(p, next, Collections.singletonMap(p.nextId, clip.id));
  }

  /**
   * Change the range of a clip in source ticks.
   *
   * <p>The range is clamped to the file and to at least one tick.
   */
  public static Project trim(Project p, int clipId, int start, int end) {
    Clip clip = p.clip(clipId);
    if (clip == null) return p;
    int from = Limits.clamp(start, clip.sourceStart, clip.sourceEnd - 1);
    int to = Limits.clamp(end, clip.sourceStart + 1, clip.sourceEnd);
    if (from >= to) {
      // the start was dragged past the end
      if (to == clip.end) from = to - 1;
      else if (from == clip.start) to = from + 1;
      else return p;
    }
    return update(p, new Clip(clip.id, clip.source, clip.sourceStart, clip.sourceEnd, from, to, clip.speed, clip.fadeIn,
        clip.fadeOut, clip.crossfade, clip.volume, clip.volumes, clip.keys, clip.path, clip.skipBlur, clip.timeOfDay, clip.packs));
  }

  /**
   * Insert a copy right after the clip. The copy has no fade in.
   */
  public static Project duplicate(Project p, int clipId) {
    Clip clip = p.clip(clipId);
    return clip == null ? p : insertClips(p, p.clips.indexOf(clip) + 1, Collections.singletonList(clip.withFadeIn(0)));
  }

  /**
   * Cut spans out of a clip, each widened by 3 ticks. The clip is removed if nothing is left of it.
   */
  public static Project cutOut(Project p, int clipId, List<Span> sourceSpans) {
    Clip clip = p.clip(clipId);
    if (clip == null || sourceSpans == null) return p;
    List<Span> left = new ArrayList<>();
    left.add(new Span(clip.start, clip.end));
    for (Span span : sourceSpans) {
      if (span == null || span.length() == 0) continue;
      int start = span.start - CUT_MARGIN, end = span.end + CUT_MARGIN;
      List<Span> rest = new ArrayList<>();
      for (Span piece : left) {
        if (end <= piece.start || start >= piece.end) {
          rest.add(piece);
          continue;
        }
        if (start > piece.start) rest.add(new Span(piece.start, start));
        if (end < piece.end) rest.add(new Span(end, piece.end));
      }
      left = rest;
    }
    if (left.size() == 1 && left.get(0).length() == clip.end - clip.start) return p;
    int index = p.clips.indexOf(clip);
    List<Clip> next = new ArrayList<>(p.clips);
    next.remove(index);
    Map<Integer, Integer> origin = new HashMap<>();
    for (int i = 0; i < left.size(); i++) {
      boolean first = i == 0, last = i == left.size() - 1;
      Clip piece = new Clip(first ? clip.id : p.nextId + i - 1, clip.source, clip.sourceStart, clip.sourceEnd,
          left.get(i).start, left.get(i).end, clip.speed, first ? clip.fadeIn : 0, last ? clip.fadeOut : 0,
          last ? clip.crossfade : 0, clip.volume, clip.volumes, clip.keys, clip.path, clip.skipBlur, clip.timeOfDay, clip.packs);
      origin.put(piece.id, clip.id);
      next.add(index + i, piece);
    }
    return follow(p, next, origin);
  }

  /**
   * Replace the clip which has the same id.
   */
  public static Project update(Project p, Clip changed) {
    Clip clip = changed == null ? null : p.clip(changed.id);
    if (clip == null || clip.equals(changed)) return p;
    List<Clip> next = new ArrayList<>(p.clips);
    next.set(next.indexOf(clip), changed);
    return follow(p, next, null);
  }

  /**
   * Point every clip of a missing file to another one. The ticks are clamped to the new file.
   */
  public static Project relink(Project p, SourceId missing, LibraryItem found) {
    if (missing == null || found == null || !found.playable()) return p;
    List<Clip> next = new ArrayList<>(p.clips);
    next.replaceAll(c -> {
      if (!missing.equals(c.source)) return c;
      boolean elsewhere = c.start >= found.endTick || c.end <= found.startTick;
      int start = elsewhere ? found.startTick : c.start;
      return new Clip(c.id, found.id, found.startTick, found.endTick, start, start + c.end - c.start, c.speed, c.fadeIn,
          c.fadeOut, c.crossfade, c.volume, c.volumes, c.keys, c.path, c.skipBlur, c.timeOfDay, c.packs);
    });
    return next.equals(p.clips) ? p : follow(p, next, null);
  }

  /**
   * Show these clips with other resource packs.
   *
   * <p>See {@link Clip#packs}.
   */
  public static Project packs(Project p, Collection<Integer> clipIds, List<String> packs) {
    List<Clip> clips = new ArrayList<>(p.clips);
    clips.replaceAll(clip -> clipIds.contains(clip.id) ? clip.withPacks(packs) : clip);
    return clips.equals(p.clips) ? p : p.withClips(clips);
  }

  /**
   * Add a key, replacing the one at the same tick.
   */
  public static Project putKey(Project p, int clipId, CameraKey key) {
    Clip clip = p.clip(clipId);
    if (clip == null || key == null) return p;
    List<CameraKey> keys = new ArrayList<>(clip.keys);
    // the later one stays if there are two at the same tick
    keys.add(key);
    return update(p, clip.withKeys(keys));
  }

  /**
   * Move a key. This is refused if there is another key at the new tick.
   */
  public static Project moveKey(Project p, int clipId, int fromTick, int toTick) {
    Clip clip = p.clip(clipId);
    CameraKey key = clip == null ? null : key(clip, fromTick);
    if (key == null || key(clip, toTick) != null) return p;
    List<CameraKey> keys = new ArrayList<>(clip.keys);
    keys.set(keys.indexOf(key), key.withTick(toTick));
    return update(p, clip.withKeys(keys));
  }

  public static Project removeKey(Project p, int clipId, int tick) {
    Clip clip = p.clip(clipId);
    if (clip == null || key(clip, tick) == null) return p;
    List<CameraKey> keys = new ArrayList<>(clip.keys);
    keys.removeIf(k -> k.tick == tick);
    return update(p, clip.withKeys(keys));
  }

  public static Project clearKeys(Project p, int clipId) {
    Clip clip = p.clip(clipId);
    return clip == null ? p : update(p, clip.withKeys(null));
  }

  private static CameraKey key(Clip clip, int tick) {
    for (CameraKey key : clip.keys) if (key.tick == tick) return key;
    return null;
  }

  /**
   * Add a title, which gets a new id.
   */
  public static Project addTitle(Project p, Title title) {
    if (title == null) return p;
    List<Title> titles = new ArrayList<>(p.titles);
    titles.add(title.withId(p.nextId));
    return p.withTitles(titles);
  }

  public static Project update(Project p, Title changed) {
    Title title = changed == null ? null : p.title(changed.id);
    if (title == null || title.equals(changed)) return p;
    List<Title> titles = new ArrayList<>(p.titles);
    titles.set(titles.indexOf(title), changed);
    return p.withTitles(titles);
  }

  public static Project removeTitle(Project p, int titleId) {
    if (p.title(titleId) == null) return p;
    List<Title> titles = new ArrayList<>(p.titles);
    titles.removeIf(t -> t.id == titleId);
    return p.withTitles(titles);
  }

  /**
   * Set the range, clamped to the project. An empty range or one of the whole project removes it.
   */
  public static Project range(Project p, Span rangeOrNull) {
    Span range = rangeOrNull == null ? null : range(p, rangeOrNull.start, rangeOrNull.end);
    return range == null ? p.range == null ? p : p.withRange(null) : range.equals(p.range) ? p : p.withRange(range);
  }

  private static Span range(Project p, Integer start, Integer end) {
    if (start == null || end == null) return null;
    Span range = new Span(Math.max(0, start), Math.min(p.duration(), end));
    return range.length() == 0 || range.length() == p.duration() ? null : range;
  }

  /**
   * Keep only what is inside the range, for exports.
   *
   * <p>Inside a crossfade the first or last clip begins or ends without it.
   */
  public static Project cropToRange(Project p) {
    if (p.range == null) return p;
    int start = Math.max(0, p.range.start), end = Math.min(p.duration(), p.range.end);
    if (start >= end) return p.withRange(null);
    int first = p.clipIndexAt(start), last = first;
    while (p.clipStart(last) + p.clips.get(last).duration() < end) last++;
    List<Clip> next = new ArrayList<>(p.clips.subList(first, last + 1));
    // move the end first, as both can be the same clip
    Clip clip = next.get(last - first);
    int kept = end - p.clipStart(last);
    if (kept < clip.duration())
      clip = clip.withEnd(clip.start + (int) (((long) kept * clip.speed.num + clip.speed.den - 1) / clip.speed.den))
          .withFadeOut(0);
    next.set(last - first, clip.withCrossfade(0));
    if (start > p.clipStart(first))
      next.set(0, next.get(0).withStart(p.sourceTick(first, start)).withFadeIn(0));
    List<Title> titles = new ArrayList<>();
    for (Title t : p.titles)
      if (t.end > start && t.start < end) titles.add(place(t, Math.max(0, t.start - start), Math.min(end, t.end) - start));
    return new Project(p.name, next, titles, null, p.nextId, p.style);
  }

  /**
   * Put projects one after another into a new one, each without what is outside of its range.
   */
  public static Project join(String name, List<Project> all) {
    List<Clip> clips = new ArrayList<>();
    List<Title> titles = new ArrayList<>();
    int id = 1, at = 0;
    for (Project one : all) {
      Project p = cropToRange(one);
      for (int i = 0; i < p.clips.size(); i++) {
        Clip clip = p.clips.get(i).withId(id++);
        clips.add(i == p.clips.size() - 1 ? clip.withCrossfade(0) : clip);
      }
      for (Title t : p.titles) titles.add(t.withId(id++).withEnd(t.end + at).withStart(t.start + at));
      at += p.duration();
    }
    return new Project(name, clips, titles, null, id, null);
  }

  /**
   * Returns the keys which shape the path of a clip, or an empty list if there is none inside the clip or its
   * neighbors.
   *
   * <p>Neighbors which continue in the same file count too, so a split does not change the camera. Keys outside of a
   * trimmed clip still shape its path.
   */
  public static List<CameraKey> activeKeys(Project p, int clipIndex) {
    if (clipIndex < 0 || clipIndex >= p.clips.size()) return Collections.emptyList();
    int first = clipIndex, last = clipIndex;
    while (first > 0 && linked(p.clips.get(first - 1), p.clips.get(first))) first--;
    while (last < p.clips.size() - 1 && linked(p.clips.get(last), p.clips.get(last + 1))) last++;
    Clip clip = p.clips.get(clipIndex);
    TreeMap<Integer, CameraKey> keys = new TreeMap<>();
    addActive(keys, clip);
    for (int i = first; i <= last; i++) addActive(keys, p.clips.get(i));
    if (keys.isEmpty()) return Collections.emptyList();
    for (CameraKey key : clip.keys)
      if (key.tick < p.clips.get(first).start || key.tick > p.clips.get(last).end) keys.putIfAbsent(key.tick, key);
    return Collections.unmodifiableList(new ArrayList<>(keys.values()));
  }

  private static boolean linked(Clip a, Clip b) {
    return a.source != null && a.source.equals(b.source) && a.end == b.start;
  }

  private static void addActive(TreeMap<Integer, CameraKey> keys, Clip clip) {
    for (CameraKey key : clip.keys) if (key.tick >= clip.start && key.tick <= clip.end) keys.putIfAbsent(key.tick, key);
  }

  /**
   * Move a title by setting both times at once, as setting them one after the other would stop at the old one.
   */
  private static Title place(Title t, int start, int end) {
    return t.withStart(0).withEnd(end).withStart(start);
  }

  /**
   * Replace the clips and make titles and the range follow the picture.
   *
   * @param origin The ids of new clips and the old ones they are a part of.
   */
  private static Project follow(Project p, List<Clip> clips, Map<Integer, Integer> origin) {
    Project next = p.withClips(clips);
    if (p.titles.isEmpty() && p.range == null) return next;
    Moves moves = new Moves(p, next, origin);
    List<Title> titles = new ArrayList<>();
    for (Title t : p.titles) {
      boolean gone = !moves.kept(t.start);
      int start = moves.start(t.start);
      int end = gone ? moves.end(t.end) : start + t.end - t.start;
      if (t.end <= p.duration()) end = Math.min(end, next.duration());
      if (end > start) titles.add(place(t, start, end));
    }
    Span range = null;
    if (p.range != null) {
      int start = moves.start(p.range.start), end = moves.end(p.range.end);
      if (end <= start && moves.kept(p.range.start)) end = start + p.range.length();
      range = range(next, start, end);
    }
    return new Project(p.name, clips, titles, range, next.nextId, p.style);
  }

  /**
   * Finds the place of a picture after an edit.
   */
  private static final class Moves {
    private final Project old, now;

    /**
     * The new indexes for each old id.
     */
    private final Map<Integer, List<Integer>> pieces = new HashMap<>();

    Moves(Project old, Project now, Map<Integer, Integer> origin) {
      this.old = old;
      this.now = now;
      Set<Integer> known = new HashSet<>();
      for (Clip clip : old.clips) known.add(clip.id);
      for (int i = 0; i < now.clips.size(); i++) {
        int id = now.clips.get(i).id;
        Integer from = origin != null && origin.containsKey(id) ? origin.get(id) : known.contains(id) ? (Integer) id : null;
        if (from != null) pieces.computeIfAbsent(from, k -> new ArrayList<>()).add(i);
      }
    }

    private double source(int index, double tick) {
      Clip clip = old.clips.get(index);
      return clip.start + (tick - old.clipStart(index)) * clip.speed.num / clip.speed.den;
    }

    /**
     * Whether the picture at this old tick still exists.
     */
    boolean kept(int tick) {
      if (tick >= old.duration()) return true;
      int index = old.clipIndexAt(tick);
      double source = source(index, tick);
      for (int i : pieces.getOrDefault(old.clips.get(index).id, Collections.emptyList()))
        if (source >= now.clips.get(i).start && source < now.clips.get(i).end) return true;
      return false;
    }

    int start(int tick) {
      if (tick >= old.duration()) return tick - old.duration() + now.duration();
      int index = old.clipIndexAt(tick);
      double source = source(index, tick);
      for (int i : pieces.getOrDefault(old.clips.get(index).id, Collections.emptyList())) {
        Clip clip = now.clips.get(i);
        if (source < clip.end) return now.clipStart(i) + offset(clip, source);
      }
      // everything after this is gone, so use the next picture that is left
      for (int next = index + 1; next < old.clips.size(); next++) {
        List<Integer> left = pieces.get(old.clips.get(next).id);
        if (left != null) return now.clipStart(left.get(0));
      }
      return now.duration();
    }

    /**
     * Returns the new place of the end of something, which moves with the picture before it.
     */
    int end(int tick) {
      if (tick <= 0) return 0;
      if (tick > old.duration()) return tick - old.duration() + now.duration();
      int index = old.clipIndexAt(tick - 1);
      double source = source(index, tick);
      List<Integer> left = pieces.getOrDefault(old.clips.get(index).id, Collections.emptyList());
      for (int k = left.size() - 1; k >= 0; k--) {
        Clip clip = now.clips.get(left.get(k));
        if (source > clip.start) return now.clipStart(left.get(k)) + offset(clip, source);
      }
      for (int before = index - 1; before >= 0; before--) {
        List<Integer> kept = pieces.get(old.clips.get(before).id);
        if (kept == null) continue;
        int last = kept.get(kept.size() - 1);
        return now.clipStart(last) + now.clips.get(last).duration();
      }
      return 0;
    }

    private static int offset(Clip clip, double source) {
      double offset = (source - clip.start) * clip.speed.den / clip.speed.num;
      return (int) Math.max(0, Math.min(clip.duration(), Math.round(offset)));
    }
  }
}
