package dev.replay.ui;

import dev.sapphire.text.T;
import dev.replay.api.ExportEstimate;
import dev.replay.api.ExportJob;
import dev.replay.api.ExportSettings;
import dev.replay.api.Project;
import dev.replay.api.ReplayError;
import dev.replay.api.Replays;
import dev.replay.ui.Batch.Entry;
import dev.replay.ui.Batch.State;
import dev.replay.ui.kit.Look;
import dev.replay.ui.kit.Scroll;
import dev.replay.ui.kit.TextBox;
import dev.replay.ui.kit.Ui;
import java.io.File;
import java.util.List;

/**
 * The page of the library which renders several videos in one go.
 */
final class RenderPage {
  private static final float ROW = 42, STEP = ROW + 3, SIDE = 206;

  private final LibraryScreen screen;
  private final Runnable leave;
  final Batch batch;
  private final ExportPanel panel;
  private final Scroll scroll = new Scroll();
  private final TextBox name = new TextBox(64).placeholder("Name");

  /**
   * The row that is dragged and where the pointer holds it.
   */
  private Entry held;
  private float heldAt, rowsTop;
  private long estimatedAt;
  private long least, most, seconds;
  private ReplayError problem;
  private ExportSettings estimatedWith;
  private int estimatedFor;

  /**
   * @param leave Invoked to go back to the list.
   */
  RenderPage(LibraryScreen screen, Batch batch, Runnable leave) {
    this.screen = screen;
    this.batch = batch;
    this.leave = leave;
    panel = new ExportPanel(screen, batch.work, null, () -> {
      List<Entry> all = batch.usable();
      return all.isEmpty() ? null : all.get(0).project;
    });
    String first = batch.entries.isEmpty() ? "" : batch.entries.get(0).name;
    batch.name = LibraryScreen.fileName(first);
    name.text(batch.name);
    name.typing = text -> batch.name = LibraryScreen.fileName(text);
  }

  void release() {
    if (batch.busy()) batch.cancel();
  }

  /**
   * Go back to the list, or ask first while something is made.
   */
  void back() {
    if (batch.busy()) batch.work.askToStop(batch::cancel);
    else leave.run();
  }

  void draw(Ui ui, float x, float y, float w, float h, float right) {
    batch.step();
    if (!batch.started() && batch.work.stage == Exporting.Stage.FAILED) {
      screen.warn(Words.error(batch.work.error));
      batch.work.clear();
    }
    float side = ui.snap(right - SIDE), wide = side - x - 12;
    boolean busy = batch.busy(), done = batch.finished();
    top(ui, x, y, wide, busy || done);
    list(ui, x, y + 34, wide, h - 34, busy || done);
    ui.rect(side, y - 10, ui.px, h + 23, Look.LINE);
    float t = ui.ease(this, 4, busy || done ? 1 : 0, Look.PAGE), keep = ui.fade;
    boolean alive = ui.live;
    if (t < 1) {
      ui.fade = keep * (1 - t);
      ui.live = alive && !busy && !done;
      panel.rows(ui, side, y - 10, SIDE - 1, h + 23 - 74);
      foot(ui, side, y + h + 13 - 74, SIDE);
    }
    if (t > 0) {
      ui.fade = keep * t;
      ui.live = alive && (busy || done);
      progress(ui, side + 12, y + 2, SIDE - 24, done);
    }
    ui.fade = keep;
    ui.live = alive;
  }

  private void top(Ui ui, float x, float y, float w, boolean locked) {
    ui.iconButton("render back", "chevron-left", x - 5, y + 1, 22, false, true, Look.SOFT, this::back).tip("Back", "Esc");
    String[] ways = {"Separate videos", "One video"};
    float sw = Math.max(190, ui.width(ways[0], 9.5F) + ui.width(ways[1], 9.5F) + 36), keep = ui.fade;
    boolean alive = ui.live;
    ui.live &= !locked;
    ui.fade *= 1 - 0.5F * ui.lit("render locked", locked);
    ui.segments("render way", ways, batch.together ? 1 : 0, x + 22, y + 2, sw, 20, i -> batch.together = i == 1);
    float in = ui.ease("render way", 5, batch.together ? 1 : 0, Look.PAGE), left = x + 22 + sw + 8, room = Math.min(190, x + w - left);
    if (in > 0.01F && room > 50) {
      ui.fade *= in;
      ui.live &= batch.together;
      ui.field(name, left, y + 2, room, 20, null);
    }
    ui.fade = keep;
    ui.live = alive;
  }

  private void list(Ui ui, float x, float y, float w, float h, boolean locked) {
    float content = batch.entries.size() * STEP - 3;
    rowsTop = y;
    scroll.step(ui, content, h);
    ui.zone("render list", x, y, w, h).wheel(n -> scroll.by(-n * 90));
    ui.clip(x - 2, y - 1, w + 4, h + 2);
    if (held != null && !ui.pressing(Ui.key(held, "row"))) held = null;
    for (int pass = 0; pass < 2; pass++)
      for (int i = 0; i < batch.entries.size(); i++) {
        Entry entry = batch.entries.get(i);
        // the dragged one lies over the others
        if (entry == held != (pass == 1)) continue;
        float at = ui.ease(entry, 4, i * STEP, Look.GLIDE), top = y + at - scroll.at;
        if (entry == held) {
          top = Math.max(y - 4, Math.min(y + h - ROW + 4, ui.my - heldAt));
          ui.set(entry, 4, top - y + scroll.at);
        }
        if (top + ROW < y || top > y + h) continue;
        row(ui, entry, i, x, ui.snap(top), w, locked);
      }
    ui.unclip();
    ui.edges(scroll, x - 2, y - 1, w + 4, h + 2, Look.PANEL);
    ui.scrollbar(scroll, x + w + 4, y, h, content);
  }

  private void row(Ui ui, Entry entry, int index, float x, float y, float w, boolean locked) {
    Object id = Ui.key(entry, "row"), remove = Ui.key(entry, "remove");
    boolean hover = !locked && (ui.over(id) || ui.over(remove) || entry == held), running = entry == batch.now() || batch.together && batch.now() != null;
    float t = ui.hot(id, hover), art = 62, tall = ROW - 8, left = x + 22 + art + 10, middle = y + ROW / 2, keep = ui.fade;
    ui.fill(x, y, w, ROW, 7, Look.mix(Look.mix(0xFF14181F, 0xFF1B2028, t), 0xFF17233A, ui.lit(id, running)));
    if (!locked && batch.entries.size() > 1)
      ui.zone(id, x, y, w, ROW).press(() -> heldAt = ui.pressY() - y).drag((dx, dy, done) -> {
        held = done ? null : entry;
        int to = Math.max(0, Math.min(batch.entries.size() - 1, Math.round((dy - heldAt - rowsTop + scroll.at) / STEP)));
        int from = batch.entries.indexOf(entry);
        if (to != from) batch.entries.add(to, batch.entries.remove(from));
      });
    ui.centered(String.valueOf(index + 1), x + 11, middle, 9.5F, Look.DIM);
    Sources.picture(ui, entry.cover, entry.coverTick, x + 22, y + 4, art, tall, 4, -1);
    State state = batch.together ? running ? State.RUNNING : batch.whole.state == State.DONE ? State.DONE : entry.state == State.FAILED ? State.FAILED : State.WAITING : entry.state;
    float right = x + w - 10;
    String length = entry.project == null ? "" : Words.length(entry.ticks());
    if (!locked) {
      ui.fade = keep * Math.max(0.35F, t);
      ui.iconButton(remove, "x", right - 16, middle - 10, 20, false, true, () -> {
        batch.entries.remove(entry);
        if (batch.entries.isEmpty()) leave.run();
      }).tip("Leave it out");
      ui.fade = keep;
      right -= 24;
    }
    String says = state == State.DONE ? batch.together ? "" : Words.bytes(entry.bytes) : state == State.FAILED ? "" : state == State.RUNNING && !batch.together
        ? T.percent(String.valueOf(Math.round(100 * Math.max(0, batch.work.progress())))) : length;
    if (state == State.DONE) {
      ui.icon("check", right - 12, middle - 6, 12, Look.GOOD);
      right -= 18;
    }
    if (state == State.FAILED) {
      ui.icon("triangle-alert", right - 12, middle - 6, 12, Look.WARN);
      right -= 18;
    }
    ui.digits(says, right - ui.digitsWidth(says, 9.5F), middle, 9.5F, state == State.RUNNING ? Look.TEXT : Look.MUTED);
    float room = right - (says.isEmpty() ? 0 : ui.digitsWidth(says, 9.5F) + 10) - left;
    String detail;
    int color = Look.MUTED;
    if (state == State.FAILED) {
      detail = Words.error(entry.error);
      color = Look.WARN;
    } else if (entry.missing) {
      detail = "The file of a clip is gone";
      color = Look.WARN;
    } else if (state == State.RUNNING && !batch.together) detail = batch.work.doing();
    else if (entry.file != null) detail = T.raw(entry.file.getName());
    else detail = entry.project == null ? "" : T.n(entry.project.clips.size(), "%d clip / %d clips");
    ui.text(ui.trim("§l" + EditorScreen.named(entry.name), room), left, middle - 6, 10, 0xFFEEF2FA);
    ui.text(ui.trim(detail, room, 9), left, middle + 7, 9, color);
    if (state == State.RUNNING && !batch.together) ui.progress(Ui.key(entry, "bar"), x + 7, y + ROW - 3.5F, w - 14, 2, Math.max(0, batch.work.progress()));
  }

  /**
   * Add up what every video needs, which is done again when something changed and otherwise once a second.
   */
  private void estimate() {
    List<Entry> all = batch.usable();
    ExportSettings with = panel.settings();
    int what = 31 * batch.entries.hashCode() + all.size() * 2 + (batch.together ? 1 : 0);
    if (with.equals(estimatedWith) && what == estimatedFor && System.nanoTime() - estimatedAt < 1_000_000_000L) return;
    estimatedWith = with;
    estimatedFor = what;
    estimatedAt = System.nanoTime();
    least = most = seconds = 0;
    problem = null;
    if (batch.together) {
      if (!all.isEmpty()) count(batch.joined(), batch.joined(panel));
    } else for (Entry entry : all) count(entry.project, panel.settings(entry.project));
  }

  private void count(Project project, ExportSettings settings) {
    ExportEstimate one = Replays.engine().exporter().estimate(project, settings);
    least += one.minBytes;
    most += one.maxBytes;
    seconds = one.seconds < 0 || seconds < 0 ? -1 : seconds + one.seconds;
    // a missing ffmpeg is offered when the button is pressed
    if (problem == null && one.problem != null && one.problem.code != ReplayError.Code.FFMPEG_MISSING) problem = one.problem;
  }

  private void foot(Ui ui, float x, float y, float w) {
    estimate();
    int count = batch.usable().size();
    // what one video cannot have does not stop the others
    boolean blocked = problem != null && (batch.together || count == 1 || problem.code == ReplayError.Code.DISK_LOW), ready = count > 0 && !batch.reading();
    ui.rect(x, y, w, ui.px, Look.LINE);
    String first = T.n(batch.together ? 1 : count, "%d video / %d videos") + ", " + T.f("%s long", Words.length(batch.ticks()));
    ui.text(ui.trim(first, w - 24, 9.5F), x + 12, y + 13, 9.5F, Look.SOFT);
    String second = problem != null ? Words.error(problem) : most <= 0 ? "" : T.f("%s to %s", Words.bytes(least), Words.bytes(most)) + (seconds < 0 ? "" : T.f(", takes %s", Words.about(seconds)));
    ui.text(ui.trim(second, w - 24, 9.5F), x + 12, y + 26, 9.5F, Look.mix(Look.MUTED, Look.WARN, ui.lit("render problem", problem != null)));
    String label = batch.together ? T.t("Render one video") : T.n(count, "Render %d video / Render %d videos");
    ui.button("render now", label, "film", x + 12, y + 39, w - 24, 25, Ui.PRIMARY, ready && !blocked, this::start);
  }

  private void start() {
    if (batch.together && batch.name.trim().isEmpty()) batch.name = "Untitled";
    Away.leaveTo(screen, "export", () -> batch.start(panel));
  }

  private void progress(Ui ui, float x, float y, float w, boolean done) {
    float high = w * 9 / 16;
    ExportJob job = batch.work.job();
    if (!done) {
      ui.fill(x, y, w, high, 5, 0xFF08090C);
      Entry now = batch.now();
      if (now != null) Sources.picture(ui, now.cover, now.coverTick, x, y, w, high, 5, -1);
      if (job != null && job.preview() != null && job.preview().texture != 0) Picture.draw(ui, job.preview(), Picture.fit(ui, panel.shape(), x, y, w, high), 0, -1);
      float all = batch.work.stage == Exporting.Stage.DOWNLOADING ? batch.work.progress() : batch.progress();
      float at = y + high + 16;
      String percent = T.percent(String.valueOf((int) (100 * Math.max(0, all)))), doing = batch.started() && !batch.together ? T.f("Video %d of %d", batch.number(), batch.usable().size()) : batch.work.doing();
      float pw = ui.digitsWidth(percent, 12);
      ui.text(ui.trim("§l" + doing, w - pw - 8, 12), x, at, 12, Look.TEXT);
      ui.digits(percent, x + w - pw, at, 12, Look.TEXT);
      ui.progress("render all", x, at + 13, w, 4, all);
      String left = batch.left();
      if (!left.isEmpty()) ui.digits(left, x, at + 27, 9.5F, Look.MUTED);
      ui.button("render cancel", "Cancel", "x", x, at + 40, w, 23, Ui.RAISED, true, this::back).tip("Cancel", "Esc");
      return;
    }
    List<File> files = batch.files();
    int failed = batch.count(State.FAILED);
    long bytes = 0;
    if (batch.together) bytes = batch.whole.bytes;
    else for (Entry entry : batch.entries) bytes += entry.bytes;
    ui.icon(files.isEmpty() ? "triangle-alert" : "check", x, y + 3, 16, files.isEmpty() ? Look.WARN : Look.GOOD);
    String title = files.isEmpty() ? T.t("Not exported") : T.n(files.size(), "%d video saved / %d videos saved");
    ui.text(ui.trim("§l" + title, w - 24, 12), x + 24, y + 11, 12, Look.TEXT);
    String note = batch.together && batch.whole.error != null ? Words.error(batch.whole.error) : files.isEmpty() ? "" : Words.bytes(bytes);
    if (failed > 0 && !batch.together) note += (note.isEmpty() ? "" : ", ") + T.n(failed, "%d failed / %d failed");
    float at = y + 26;
    at += ui.paragraph(note, x, at, w, 9.5F, failed > 0 ? Look.WARN : Look.MUTED) + 8;
    if (!files.isEmpty()) {
      ui.button("render show", "Show in folder", "folder", x, at, w, 23, Ui.PRIMARY, true, () -> Desktop.show(files.get(files.size() - 1)));
      at += 28;
    }
    if (batch.retryable()) {
      ui.button("render again", "Try again", "refresh-cw", x, at, w, 23, files.isEmpty() ? Ui.PRIMARY : Ui.RAISED, true, batch::again);
      at += 28;
    }
    ui.button("render done", "Done", "check", x, at, w, 23, Ui.RAISED, true, leave);
  }
}
