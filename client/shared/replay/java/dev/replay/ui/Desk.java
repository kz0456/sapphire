package dev.replay.ui;

import dev.sapphire.text.T;
import dev.replay.api.CameraKey;
import dev.replay.api.CameraPose;
import dev.replay.api.Clip;
import dev.replay.api.Edits;
import dev.replay.api.Highlight;
import dev.replay.api.History;
import dev.replay.api.PlayerSession;
import dev.replay.api.Project;
import dev.replay.api.Replays;
import dev.replay.api.SourceDetails;
import dev.replay.api.Span;
import dev.replay.api.Title;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The open project with its undo steps, selection, clipboard and playhead.
 */
final class Desk {
  /**
   * A highlight at its place on the timeline.
   */
  static final class Mark {
    final Highlight highlight;
    final double tick;

    Mark(Highlight highlight, double tick) {
      this.highlight = highlight;
      this.tick = tick;
    }
  }

  private static final long SAVE_AFTER = 400_000_000L;

  /**
   * The selected clips, which are kept when the project changes.
   */
  private static List<Clip> heldClips = Collections.emptyList();
  private static List<Title> heldTitles = Collections.emptyList();
  private static CameraKey heldKey;

  private final EditorScreen screen;
  private History history;

  /**
   * What a drag shows before it is let go, or null for the last step.
   */
  private Project live;
  PlayerSession session;
  private double still;
  final Set<Integer> clips = new LinkedHashSet<>(), titles = new LinkedHashSet<>();

  /**
   * The clip and tick of the selected key, where a clip of 0 means none is selected.
   */
  int keyClip, keyTick;

  /**
   * The key that was just added, used for its animation.
   */
  int newKeyClip, newKeyTick;
  long newKeyAt;
  private long dirtyAt;

  /**
   * Whether something was changed since the project was opened.
   */
  boolean touched;
  private List<Mark> marks = Collections.emptyList();
  private Project marksOf;
  private int marksVersion;

  Desk(EditorScreen screen, Project project) {
    this.screen = screen;
    history = new History(project);
  }

  Project now() {
    return live == null ? history.now() : live;
  }

  /**
   * Returns the state before the current drag.
   */
  Project settled() {
    return history.now();
  }

  /**
   * Change the project as one step for undo.
   *
   * @param merge A key. Changes with the same one within a second become a single step.
   */
  boolean edit(Project next, String merge) {
    live = null;
    if (next.equals(history.now())) {
      show();
      return false;
    }
    history.push(next, merge);
    touched = true;
    changed();
    return true;
  }

  boolean edit(Project next) {
    return edit(next, null);
  }

  /**
   * Show a change while something is dragged, without a step for undo.
   */
  void live(Project next) {
    if (next.equals(now())) return;
    live = next;
    show();
  }

  /**
   * Turn what the drag shows into a step for undo.
   */
  boolean commit() {
    return live != null && edit(live, null);
  }

  void revert() {
    if (live == null) return;
    live = null;
    show();
  }

  private void changed() {
    show();
    dirtyAt = System.nanoTime();
  }

  private void show() {
    if (session != null) {
      session.project(now());
      screen.styled();
    }
    prune();
  }

  private void prune() {
    Project p = now();
    clips.removeIf(id -> p.clip(id) == null);
    titles.removeIf(id -> p.title(id) == null);
    if (keyClip != 0 && key() == null) keyClip = 0;
  }

  boolean canUndo() {
    return history.canUndo();
  }

  boolean canRedo() {
    return history.canRedo();
  }

  void undo(boolean redo) {
    if (redo ? !history.canRedo() : !history.canUndo()) return;
    live = null;
    if (redo) history.redo();
    else history.undo();
    changed();
  }

  void rename(String name) {
    history.rename(name);
    live = null;
  }

  boolean dirty() {
    return dirtyAt != 0;
  }

  /**
   * Save soon after the last change, rather than on every one.
   */
  void saveWhenQuiet() {
    if (dirtyAt != 0 && System.nanoTime() - dirtyAt > SAVE_AFTER) save();
  }

  void save() {
    if (dirtyAt == 0) return;
    dirtyAt = 0;
    Replays.engine().projects().save(history.now());
  }

  double time() {
    return session == null ? still : session.time();
  }

  int tick() {
    return (int) Math.floor(time() + 1e-6);
  }

  void seek(double tick) {
    tick = Math.max(0, Math.min(now().duration(), tick));
    if (session == null) still = tick;
    else session.seek(tick);
  }

  void scrub(double tick) {
    tick = Math.max(0, Math.min(now().duration(), tick));
    if (session == null) still = tick;
    else session.scrub(tick);
  }

  boolean playing() {
    return session != null && session.playing();
  }

  boolean flying() {
    return session != null && session.freeCamera().on();
  }

  /**
   * Returns the clip under the playhead, or null.
   */
  Clip clip() {
    int index = now().clipIndexAt(tick());
    return index < 0 ? null : now().clips.get(index);
  }

  /**
   * Returns the source tick under the playhead.
   */
  int source() {
    int index = now().clipIndexAt(tick());
    return index < 0 ? 0 : now().sourceTick(index, time());
  }

  void nothing() {
    clips.clear();
    titles.clear();
    keyClip = 0;
  }

  boolean empty() {
    return clips.isEmpty() && titles.isEmpty() && keyClip == 0;
  }

  void selectClip(int id) {
    nothing();
    clips.add(id);
    screen.selected();
  }

  void selectTitle(int id) {
    nothing();
    titles.add(id);
    screen.selected();
  }

  void selectKey(int clip, int tick) {
    nothing();
    keyClip = clip;
    keyTick = tick;
    screen.selected();
  }

  static void toggle(Set<Integer> set, int id) {
    if (!set.remove(id)) set.add(id);
  }

  /**
   * Returns the clip the inspector shows, which is the last one picked.
   */
  Clip chosenClip() {
    int id = 0;
    for (int one : clips) id = one;
    return id == 0 ? null : now().clip(id);
  }

  Title chosenTitle() {
    int id = 0;
    for (int one : titles) id = one;
    return id == 0 ? null : now().title(id);
  }

  CameraKey key() {
    Clip clip = keyClip == 0 ? null : now().clip(keyClip);
    if (clip != null) for (CameraKey key : clip.keys) if (key.tick == keyTick) return key;
    return null;
  }

  void split(int tick) {
    if (!edit(Edits.split(now(), tick))) screen.warn("There is already a cut here");
  }

  void delete() {
    Project p = now();
    if (keyClip != 0) p = Edits.removeKey(p, keyClip, keyTick);
    if (!clips.isEmpty()) p = Edits.removeClips(p, new ArrayList<>(clips), true);
    for (int id : titles) p = Edits.removeTitle(p, id);
    edit(p);
    nothing();
  }

  void duplicate(int clip) {
    if (edit(Edits.duplicate(now(), clip))) selectClip(now().nextId - 1);
  }

  /**
   * Duplicate a title.
   *
   * <p>The copy goes right behind it, or before it if the video ends there.
   */
  void duplicate(Title title) {
    int id = now().nextId, length = title.end - title.start, at = title.end + length <= now().duration() ? title.end : title.start - length;
    if (edit(putTitles(now(), Collections.singletonList(title), at))) selectTitle(id);
  }

  /**
   * Move titles so that the first starts at a tick, or earlier if they would end after the video.
   */
  private static Project putTitles(Project p, List<Title> some, int at) {
    int first = Integer.MAX_VALUE, last = 0;
    for (Title title : some) {
      first = Math.min(first, title.start);
      last = Math.max(last, title.end);
    }
    int by = Math.max(-first, Math.min(at - first, p.duration() - last));
    for (Title title : some) p = Edits.addTitle(p, title.withEnd(title.end + by).withStart(title.start + by));
    return p;
  }

  /**
   * Copy the selected clips, titles or key to the clipboard.
   */
  boolean copy() {
    List<Clip> some = new ArrayList<>();
    for (Clip clip : now().clips) if (clips.contains(clip.id)) some.add(clip);
    List<Title> texts = new ArrayList<>();
    for (Title title : now().titles) if (titles.contains(title.id)) texts.add(title);
    CameraKey key = key();
    if (some.isEmpty() && texts.isEmpty() && key == null) return false;
    heldClips = some;
    heldTitles = texts;
    heldKey = key;
    return true;
  }

  static boolean holds() {
    return !heldClips.isEmpty() || !heldTitles.isEmpty() || heldKey != null;
  }

  /**
   * Paste the clipboard.
   *
   * <p>Clips go behind the clip under the playhead, titles and keys to the playhead.
   */
  void paste() {
    Project p = now();
    int at = tick(), index = p.clipIndexAt(at), first = p.nextId;
    if (!heldClips.isEmpty()) {
      p = Edits.insertClips(p, index + 1, heldClips);
      at = p.clipStart(Math.min(index + 1, p.clips.size() - 1));
    }
    if (!heldTitles.isEmpty()) p = putTitles(p, heldTitles, at);
    Clip under = heldKey == null || index < 0 ? null : now().clips.get(index);
    int tick = source();
    if (under != null) p = Edits.putKey(p, under.id, heldKey.withTick(tick));
    if (!edit(p)) return;
    if (under != null) {
      selectKey(under.id, tick);
      return;
    }
    nothing();
    for (Clip clip : now().clips) if (clip.id >= first) clips.add(clip.id);
    for (Title title : now().titles) if (title.id >= first) titles.add(title.id);
    if (!heldClips.isEmpty()) seek(at);
    screen.selected();
  }

  void trimTo(boolean start) {
    Clip clip = clip();
    if (clip == null) return;
    int index = now().clips.indexOf(clip), at = source();
    if (start) {
      if (edit(Edits.trim(now(), clip.id, at, clip.end))) seek(now().clipStart(index));
    } else edit(Edits.trim(now(), clip.id, clip.start, Math.max(clip.start + 1, at)));
  }

  void range(boolean start) {
    Span old = now().range;
    int at = tick(), from = old == null ? 0 : old.start, to = old == null ? now().duration() : old.end;
    if (start) {
      from = at;
      if (to <= at) to = now().duration();
    } else {
      to = at;
      if (from >= at) from = 0;
    }
    edit(Edits.range(now(), new Span(from, to)));
  }

  void addTitle(int at) {
    int total = now().duration();
    if (total == 0) {
      screen.warn("Add a clip first");
      return;
    }
    // it would be too short to see at the very end
    int start = Math.max(0, Math.min(total - 60, at));
    Title title = new Title(0, start, Math.min(total, start + 60), T.t("Title"), 0.5F, 0.9F, 0.06F, -1, Title.Back.NONE, 4);
    int id = now().nextId;
    edit(Edits.addTitle(now(), title));
    selectTitle(id);
    screen.editTitle();
  }

  /**
   * Add a key at the playhead with the view that is shown.
   */
  void addKey() {
    Clip clip = clip();
    if (clip == null || session == null) {
      screen.warn("Add a clip first");
      return;
    }
    if (!session.settled()) {
      screen.warn("Wait for the preview, then add the key");
      return;
    }
    int at = source();
    boolean flying = flying(), back = false;
    if (!flying) for (CameraKey key : clip.keys) back |= key.tick < at && key.tick >= clip.start && !key.playerView;
    CameraKey old = null;
    for (CameraKey key : clip.keys) if (key.tick == at) old = key;
    CameraKey key = new CameraKey(at, session.shownPose(), back, old == null ? CameraKey.Easing.LINEAR : old.easing);
    edit(Edits.putKey(now(), clip.id, key));
    newKeyClip = clip.id;
    newKeyTick = at;
    newKeyAt = screen.ui().began;
    selectKey(clip.id, at);
    if (back) screen.say("The player's own view is back from here on. Fly first (F) to set a view", "eye", dev.replay.ui.kit.Look.ACCENT_SOFT, null, null);
  }

  /**
   * Give the selected key the view that is shown.
   */
  void takeView() {
    CameraKey key = key();
    if (key == null || session == null) return;
    if (!session.settled()) {
      screen.warn("Wait for the preview first");
      return;
    }
    CameraPose pose = session.shownPose();
    edit(Edits.putKey(now(), keyClip, key.withPose(pose).withPlayerView(false)));
  }

  /**
   * Move to the key before or after the playhead, over all clips.
   */
  void jumpKey(int way) {
    double now = time(), best = -1;
    int clipId = 0, tick = 0;
    Project p = now();
    for (int i = 0; i < p.clips.size(); i++) {
      Clip clip = p.clips.get(i);
      for (CameraKey key : clip.keys) {
        if (key.tick < clip.start || key.tick >= clip.end) continue;
        double at = p.timelineTick(i, key.tick);
        if (way > 0 ? at > now + 0.5 && (best < 0 || at < best) : at < now - 0.5 && at > best) {
          best = at;
          clipId = clip.id;
          tick = key.tick;
        }
      }
    }
    if (best < 0) return;
    seek(best);
    selectKey(clipId, tick);
  }

  List<Mark> marks() {
    Project p = now();
    if (p == marksOf && marksVersion == Sources.version) return marks;
    marksOf = p;
    List<Mark> all = new ArrayList<>();
    for (int i = 0; i < p.clips.size(); i++) {
      Clip clip = p.clips.get(i);
      SourceDetails details = Sources.details(clip.source);
      if (details == null) continue;
      for (Highlight h : details.highlights) if (h.tick >= clip.start && h.tick < clip.end) all.add(new Mark(h, p.timelineTick(i, h.tick)));
    }
    marksVersion = Sources.version;
    return marks = all;
  }

  /**
   * Move to the highlight before or after the playhead.
   *
   * @return Whether there was one.
   */
  boolean jumpMark(int way) {
    double now = time(), best = -1;
    for (Mark mark : marks()) if (way > 0 ? mark.tick > now + 0.5 && (best < 0 || mark.tick < best) : mark.tick < now - 0.5 && mark.tick > best) best = mark.tick;
    if (best < 0) return false;
    seek(best);
    return true;
  }

  /**
   * Move to the clip boundary before or after the playhead.
   */
  void jumpEdit(int way) {
    Project p = now();
    double now = time(), best = way > 0 ? p.duration() : 0;
    for (int i = 0; i < p.clips.size(); i++) {
      double at = p.clipStart(i);
      if (way > 0 ? at > now + 0.5 && at < best : at < now - 0.5 && at > best) best = at;
    }
    seek(best);
  }

  /**
   * Returns how many ticks with an open menu are still in the project.
   */
  int menuTicks() {
    int sum = 0;
    for (Clip clip : now().clips) {
      SourceDetails details = Sources.details(clip.source);
      if (details != null) for (Span s : details.screens) sum += Math.max(0, Math.min(clip.end, s.end) - Math.max(clip.start, s.start));
    }
    return sum;
  }

  void cutMenus() {
    Project p = now();
    int before = p.duration();
    for (Clip clip : new ArrayList<>(p.clips)) {
      SourceDetails details = Sources.details(clip.source);
      if (details != null && !details.screens.isEmpty()) p = Edits.cutOut(p, clip.id, details.screens);
    }
    if (edit(p)) screen.say(T.f("Removed %s with an open menu", Words.time(before - p.duration())));
    else screen.warn("No menu was open in these clips");
  }

  boolean missing(Clip clip) {
    dev.replay.api.LibraryItem item = Sources.item(clip.source);
    return item == null || !item.playable();
  }

  Collection<Integer> all() {
    List<Integer> ids = new ArrayList<>();
    for (Clip clip : now().clips) ids.add(clip.id);
    return ids;
  }
}
