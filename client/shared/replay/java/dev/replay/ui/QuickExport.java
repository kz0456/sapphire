package dev.replay.ui;

import dev.sapphire.text.T;
import dev.replay.api.ExportProgress;
import dev.replay.api.ExportSettings;
import dev.replay.api.LibraryItem;
import dev.replay.api.Project;
import dev.replay.api.ReplayError;
import dev.replay.ui.kit.Look;
import dev.replay.ui.kit.Ui;
import java.util.ArrayList;
import java.util.List;

/**
 * Exports a clip with one click to a file small enough for everyone on Discord, which can then be copied.
 *
 * <p>Shown as a card in the corner of the library.
 */
final class QuickExport {
  /**
   * Discord's limit without Nitro, minus room for what the container adds.
   */
  private static final long LIMIT = 19_000_000L;

  private final LibraryScreen screen;
  private final Exporting work;
  private LibraryItem item;
  private String name = "";
  private long doneAt;

  QuickExport(LibraryScreen screen) {
    this.screen = screen;
    work = new Exporting(screen);
  }

  static ReplayError.Code reason(LibraryItem item) {
    switch (item.health) {
      case WRONG_VERSION: return ReplayError.Code.WRONG_VERSION;
      case NEWER_FORMAT: return ReplayError.Code.NEWER_FORMAT;
      case UNREADABLE: return ReplayError.Code.FILE_DAMAGED;
      default: return ReplayError.Code.FILE_EMPTY;
    }
  }

  void start(LibraryItem what) {
    if (work.busy()) return;
    item = what;
    name = Sources.title(what);
    Project project = LibraryScreen.alone(what);
    work.start(project, ExportSettings.share(project, LIMIT, Prefs.export(Prefs.style(project))));
  }

  boolean running() {
    return work.busy();
  }

  void askToStop(Runnable then) {
    work.askToStop(then);
  }

  /**
   * Draw the card.
   *
   * @param right The right edge of the free area.
   * @param bottom The lower edge of the free area.
   */
  void draw(Ui ui, float right, float bottom) {
    boolean shown = work.stage != Exporting.Stage.IDLE;
    float in = ui.ease(this, 4, shown ? 1 : 0, Look.GLIDE, 0);
    if (in < 0.01F || item == null) return;
    // it has the same width from start to end, with room for both buttons in every language
    float shows = ui.buttonWidth("Show in folder", "folder"), copies = Math.max(ui.buttonWidth("Copy file", "copy"), ui.buttonWidth("Copied", "check"));
    float wide = Math.max(250, shows + copies + 50), spare = (wide - 50 - shows - copies) / 2;
    boolean finished = work.stage == Exporting.Stage.DONE, failed = work.stage == Exporting.Stage.FAILED;
    List<String> notes = new ArrayList<>();
    if (finished) for (ExportProgress.Warning warning : work.warnings) notes.addAll(ui.wrap(Words.warning(warning), wide - 20, 9));
    float h = ui.ease(this, 5, finished ? 84 + 12 * notes.size() : failed ? 78 : 60, Look.GLIDE), x = ui.snap(right - wide), y = ui.snap(bottom - h + (1 - in) * 10);
    float keep = ui.fade;
    ui.fade *= in;
    ui.block(this, x, y, wide, h);
    ui.fill(x - 1, y + 1, wide + 2, h + 3, 11, 0x40000000);
    ui.fill(x, y, wide, h, 10, Look.POPUP);
    ui.outline(x, y, wide, h, 10, 0x30FFFFFF);
    Sources.picture(ui, item.id, item.thumbnailTick, x + 9, y + 9, 60, 34, 4, -1);
    float left = x + 78, room = wide - 78 - 10;
    List<String> doing = ui.wrap(shown ? work.doing() : "", room - 26, 10);
    int color = failed ? Look.DANGER : Look.TEXT;
    for (int i = 0; i < Math.min(2, doing.size()); i++) ui.text("§l" + doing.get(i), left, y + 17 + i * 14, 10, color);
    String size = finished ? ", " + Words.bytes(work.bytes) : "";
    if (doing.size() < 2) ui.text(ui.trim(T.raw(name), room - ui.width(size, 9), 9) + size, left, y + 31, 9, Look.MUTED);
    for (int i = 0; i < notes.size(); i++) ui.text(notes.get(i), x + 10, y + 53 + i * 12, 9, Look.WARN);
    float t = ui.hot("export x");
    ui.icon("x", x + wide - 19, y + 11, 10, Look.mix(Look.DIM, Look.TEXT, t));
    ui.zone("export x", x + wide - 25, y + 4, 22, 22).tip(work.busy() ? "Cancel the export" : "Close").click(() -> {
      if (work.busy()) work.askToStop(null);
      else work.clear();
    });
    if (work.busy()) {
      float at = work.progress();
      ui.progress("export bar", x + 10, y + 49, wide - 20 - 74, 3, at);
      String text = work.left().isEmpty() ? at < 0 ? "" : T.percent(String.valueOf(Math.round(at * 100))) : work.left();
      ui.digits(text, x + wide - 10 - ui.digitsWidth(text, 9), y + 50.5F, 9, Look.MUTED);
    } else if (finished) {
      float bw = shows + spare, top = y + h - 30, gear = x + wide - 30;
      ui.button("export show", "Show in folder", "folder", x + 10, top, bw, 20, Ui.PRIMARY, true, work::show);
      ui.button("export copy", work.copied == 2 ? "Copied" : "Copy file", work.copied == 2 ? "check" : "copy", x + 15 + bw, top, copies + spare, 20, Ui.RAISED,
          work.copied != 1, work::copy).tip("Paste it into Discord with Ctrl+V");
      ui.iconButton("export folder", "settings", gear, top, 20, false, true, () -> screen.open(Folders.videosMenu(screen).under(gear, top, top + 20)))
          .tip("Where videos are saved");
    } else if (failed && work.error != null && work.error.code == ReplayError.Code.LIMIT_TOO_SMALL) {
      ui.button("export cut", "Cut it in the editor", "scissors", x + 10, y + h - 28, ui.buttonWidth("Cut it in the editor", "scissors", 130), 20, Ui.RAISED, true, () -> {
        work.clear();
        screen.edit(item);
      });
    } else if (failed) {
      ui.button("export again", "Try again", "refresh-cw", x + 10, y + h - 28, ui.buttonWidth("Try again", "refresh-cw", 90), 20, Ui.RAISED, true, work::again);
    }
    ui.fade = keep;
  }
}
