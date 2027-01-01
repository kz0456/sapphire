package dev.replay.ui;

import dev.replay.api.Clip;
import dev.replay.api.Edits;
import dev.replay.api.ExportSettings;
import dev.replay.api.LibraryItem;
import dev.replay.api.Project;
import dev.replay.api.ReplayError;
import dev.replay.api.Replays;
import dev.replay.api.SourceId;
import dev.replay.api.Style;
import dev.replay.ui.kit.ClipsScreen;
import dev.sapphire.text.T;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Several projects to render one after another, each into its own video or all into one.
 *
 * <p>Must be used from the client thread.
 */
final class Batch {
  enum State { WAITING, RUNNING, DONE, FAILED }

  static final class Entry {
    /**
     * The name of the video, as it is shown.
     */
    final String name;
    final SourceId cover;
    final int coverTick;

    /**
     * What is rendered, or null while it is read.
     */
    Project project;

    /**
     * Whether the file of a clip is gone.
     */
    boolean missing;
    State state = State.WAITING;
    ReplayError error;
    File file;
    long bytes;

    private Entry(String name, SourceId cover, int coverTick) {
      this.name = name;
      this.cover = cover;
      this.coverTick = coverTick;
    }

    int ticks() {
      return project == null ? 0 : project.range == null ? project.duration() : project.range.length();
    }
  }

  final List<Entry> entries = new ArrayList<>();

  /**
   * Whether everything goes into one video.
   */
  boolean together;

  /**
   * The name of the one video.
   */
  String name = "";

  final Exporting work;
  private ExportPanel panel;
  private boolean started;

  /**
   * When it began and how much was already done then.
   */
  private long startedAt;
  private float before;
  private Entry now;

  /**
   * The state of the one video.
   */
  final Entry whole = new Entry("", null, 0);

  Batch(ClipsScreen screen) {
    work = new Exporting(screen);
  }

  void add(LibraryItem item) {
    Entry entry = new Entry(Sources.title(item), item.id, item.thumbnailTick);
    entry.project = LibraryScreen.alone(item);
    entries.add(entry);
  }

  /**
   * Add a saved project, which is read from the disk.
   */
  void add(String project, SourceId cover, int coverTick) {
    Entry entry = new Entry(project, cover, coverTick);
    entries.add(entry);
    Replays.engine().projects().load(project).onEnd(job -> {
      if (job.result() == null) {
        entry.state = State.FAILED;
        entry.error = job.error() == null ? ReplayError.of(ReplayError.Code.FILE_DAMAGED) : job.error();
        return;
      }
      entry.project = job.result().project;
      entry.missing = !job.result().missing.isEmpty();
    });
  }

  boolean reading() {
    for (Entry entry : entries) if (entry.project == null && entry.state == State.WAITING) return true;
    return false;
  }

  /**
   * Returns what can be rendered. One with a lost clip would only fail half way.
   */
  List<Entry> usable() {
    List<Entry> out = new ArrayList<>();
    for (Entry entry : entries) if (entry.project != null && !entry.missing && !entry.project.clips.isEmpty()) out.add(entry);
    return out;
  }

  int ticks() {
    int sum = 0;
    for (Entry entry : usable()) sum += entry.ticks();
    return sum;
  }

  /**
   * Returns the number of the video which is made now.
   */
  int number() {
    int made = 0;
    for (Entry entry : usable()) if (entry.state == State.DONE || entry.state == State.FAILED) made++;
    return Math.min(usable().size(), made + 1);
  }

  int count(State state) {
    if (together) return whole.state == state ? 1 : 0;
    int sum = 0;
    for (Entry entry : entries) if (entry.state == state) sum++;
    return sum;
  }

  boolean started() {
    return started;
  }

  boolean busy() {
    return work.busy() || started && !finished();
  }

  boolean finished() {
    return started && now == null && (together ? whole.state != State.WAITING : count(State.WAITING) == 0);
  }

  Entry now() {
    return now;
  }

  /**
   * Returns the one video with everything in it.
   */
  Project joined() {
    List<Project> all = new ArrayList<>();
    for (Entry entry : usable()) all.add(entry.project);
    return Edits.join(name, all);
  }

  /**
   * Returns the settings of the one video, where each clip keeps the look of its project.
   */
  ExportSettings joined(ExportPanel from) {
    List<Style> styles = new ArrayList<>();
    ExportSettings first = null;
    for (Entry entry : usable()) {
      ExportSettings s = from.settings(entry.project);
      if (first == null) first = s;
      Style style = new Style(s.grade, s.view);
      for (Clip clip : Edits.cropToRange(entry.project).clips) styles.add(style);
    }
    // the shape as recorded is that of the first one
    return first == null ? from.settings() : from.settings(usable().get(0).project).withStyles(styles);
  }

  void start(ExportPanel with) {
    if (busy()) return;
    panel = with;
    work.withFfmpeg(() -> {
      for (Entry entry : entries) {
        if (entry.project == null) continue;
        reset(entry);
        if (!entry.missing) continue;
        entry.state = State.FAILED;
        entry.error = ReplayError.of(ReplayError.Code.FILE_MISSING);
      }
      reset(whole);
      started = true;
      begin();
    });
  }

  private static void reset(Entry entry) {
    entry.state = State.WAITING;
    entry.error = null;
    entry.file = null;
    entry.bytes = 0;
  }

  /**
   * Render only what failed again.
   */
  void again() {
    if (!finished()) return;
    if (together) reset(whole);
    else for (Entry entry : entries) if (retryable(entry)) reset(entry);
    begin();
  }

  private static boolean retryable(Entry entry) {
    return entry.state == State.FAILED && entry.project != null && !entry.missing;
  }

  /**
   * Whether another try can make something which failed.
   */
  boolean retryable() {
    if (together) return whole.state == State.FAILED;
    for (Entry entry : entries) if (retryable(entry)) return true;
    return false;
  }

  private void begin() {
    before = progress();
    startedAt = System.nanoTime();
    next();
  }

  private void next() {
    now = null;
    if (together) {
      if (whole.state == State.WAITING) run(whole, joined(), joined(panel));
      return;
    }
    for (Entry entry : entries) {
      if (entry.state != State.WAITING) continue;
      run(entry, entry.project, panel.settings(entry.project));
      return;
    }
  }

  private void run(Entry entry, Project project, ExportSettings settings) {
    now = entry;
    entry.state = State.RUNNING;
    work.start(project, settings);
  }

  /**
   * Go on with the next one when one is finished. Called every frame.
   */
  void step() {
    if (now == null || work.busy()) return;
    if (now.state == State.RUNNING) {
      if (work.stage == Exporting.Stage.DONE) {
        now.state = State.DONE;
        now.file = work.file;
        now.bytes = work.bytes;
      } else {
        now.state = State.FAILED;
        now.error = work.error == null ? ReplayError.of(ReplayError.Code.INTERNAL) : work.error;
      }
      work.clear();
    }
    // the last one has to give back the game first
    if (Replays.engine().exporter().running() != null || Replays.engine().player().session() != null) return;
    next();
  }

  /**
   * Returns the progress of everything from 0 to 1, by length.
   */
  float progress() {
    float own = Math.max(0, work.progress());
    if (together) return whole.state == State.DONE ? 1 : own;
    float all = 0, done = 0;
    for (Entry entry : usable()) {
      int ticks = entry.ticks();
      all += ticks;
      if (entry.state == State.DONE || entry.state == State.FAILED) done += ticks;
      else if (entry == now) done += ticks * own;
    }
    return all == 0 ? 0 : done / all;
  }

  /**
   * Returns the remaining time of everything such as "1:20 left", or an empty string while it is unknown.
   */
  String left() {
    if (together || !started) return work.left();
    float done = progress() - before;
    long took = (System.nanoTime() - startedAt) / 1_000_000;
    return done < 0.02F || took < 3000 ? "" : T.f("%s left", Words.left((long) (took / done * (1 - progress()))));
  }

  void cancel() {
    work.cancel();
    if (now != null) reset(now);
    now = null;
    started = false;
  }

  /**
   * Returns the videos that were made.
   */
  List<File> files() {
    List<File> out = new ArrayList<>();
    if (together) {
      if (whole.file != null) out.add(whole.file);
    } else for (Entry entry : entries) if (entry.file != null) out.add(entry.file);
    return out;
  }
}
