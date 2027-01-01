package dev.replay.ui;

import dev.sapphire.text.T;
import dev.replay.api.Job;
import dev.replay.api.LibraryItem;
import dev.replay.api.ProjectInfo;
import dev.replay.api.Projects;
import dev.replay.api.ReplayError;
import dev.replay.api.Replays;
import dev.replay.ui.kit.Dialog;
import dev.replay.ui.kit.Look;
import dev.replay.ui.kit.Menu;
import dev.replay.ui.kit.Scroll;
import dev.replay.ui.kit.TextBox;
import dev.replay.ui.kit.Ui;
import dev.replay.ui.kit.Zone;
import dev.sui.sapphire.Gfx;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.lwjgl.input.Keyboard;

/**
 * The tab of the library with everything that was edited.
 */
final class SavedEdits {
  private static final float GAP = 8, INFO = 36, ROW = 42;

  private final LibraryScreen screen;
  private final Projects projects = Replays.engine().projects();
  private final Scroll scroll = new Scroll();
  private final TextBox rename = new TextBox(64);
  final Set<String> picked = new LinkedHashSet<>();
  private List<ProjectInfo> shown = Collections.emptyList();
  private String renaming, marked, openMenu;
  private int columns = 1;
  private float cell, tall, content, left, top, view;

  SavedEdits(LibraryScreen screen) {
    this.screen = screen;
    rename.commit = this::endRename;
    rename.cancel = () -> renaming = null;
  }

  int count() {
    return shown.size();
  }

  /**
   * Read the list again.
   */
  void update(String query) {
    List<ProjectInfo> all = new ArrayList<>();
    for (ProjectInfo one : projects.list()) {
      if (one.clips == 0) continue;
      boolean fits = true;
      for (String word : T.fold(query.trim()).split("\\s+")) fits &= T.fold(EditorScreen.named(one.name)).contains(word);
      if (fits) all.add(one);
    }
    if (Prefs.data.sort.equals("LONG")) all.sort(Comparator.comparingInt(i -> -i.duration));
    shown = all;
    picked.removeIf(name -> find(name) == null);
  }

  void toTop() {
    scroll.jump(0);
    marked = null;
  }

  private ProjectInfo find(String name) {
    for (ProjectInfo one : shown) if (one.name.equals(name)) return one;
    return null;
  }

  void list(Ui ui, float x, float y, float w, float h, float below) {
    if (ui.focus() != rename) renaming = null;
    if (!screen.popupOpen()) openMenu = null;
    boolean list = Prefs.data.list;
    columns = list ? 1 : Math.max(2, (int) ((w + GAP) / (176 + GAP)));
    cell = (w - GAP * (columns - 1)) / columns;
    tall = list ? ROW : cell * 9 / 16 + INFO;
    float step = tall + (list ? 3 : GAP), keep = ui.fade;
    int rows = (shown.size() + columns - 1) / columns;
    content = rows * step - (step - tall);
    left = x;
    top = y;
    view = h - below;
    scroll.step(ui, content, view);
    ui.zone("edit area", x, y, w, h).wheel(n -> scroll.by(-n * (list ? 90 : 120))).click(() -> marked = null);
    ui.clip(x - 2, y - 1, w + 4, view + 2);
    for (int i = 0; i < shown.size(); i++) {
      float[] at = place(i);
      if (at[1] + tall < y || at[1] > y + view) continue;
      if (list) row(ui, shown.get(i), at[0], at[1], w);
      else card(ui, shown.get(i), at[0], at[1]);
    }
    ui.fade = keep;
    ui.unclip();
    ui.edges(scroll, x - 2, y - 1, w + 4, view + 2, Look.PANEL);
    ui.scrollbar(scroll, x + w + 5, y, view, content);
  }

  private float[] place(int index) {
    float step = tall + (Prefs.data.list ? 3 : GAP);
    return new float[] {left + index % columns * (cell + GAP), screen.ui().snap(top + index / columns * step - scroll.at)};
  }

  /**
   * Returns the moment that is shown for an edit, which is the one its first clip has in the library.
   */
  private static int tick(ProjectInfo edit) {
    LibraryItem item = Sources.item(edit.cover);
    return item == null ? edit.coverTick : item.thumbnailTick;
  }

  private static String detail(ProjectInfo edit) {
    return T.n(edit.clips, "%d clip / %d clips") + ", " + Words.ago(edit.changedMillis);
  }

  private Object id(ProjectInfo edit, String part) {
    return Ui.key("edit " + part, edit.name);
  }

  private boolean hovering(Ui ui, ProjectInfo edit) {
    for (String part : new String[] {"body", "pick", "more", "open", "render"}) if (ui.over(id(edit, part))) return true;
    return edit.name.equals(openMenu);
  }

  private Zone clickable(Ui ui, ProjectInfo edit, float x, float y, float w, float h, Runnable open) {
    return ui.zone(id(edit, "body"), x, y, w, h).click(() -> {
      if (ui.ctrl || ui.shift || !picked.isEmpty()) pick(edit, ui.shift);
      else {
        Gfx.click();
        open.run();
      }
    }).right(() -> menu(edit, ui.mx, ui.my));
  }

  private Runnable open(ProjectInfo edit, float x, float y, float w, float h) {
    return () -> screen.edit(edit.name, Sources.item(edit.cover), x, y, w, h);
  }

  private void card(Ui ui, ProjectInfo edit, float x, float y) {
    float w = cell, art = tall - INFO;
    boolean pick = picked.contains(edit.name), gone = Sources.item(edit.cover) == null;
    float t = ui.hot(id(edit, "card"), hovering(ui, edit)), on = ui.lit(id(edit, "card"), pick || edit.name.equals(marked)), keep = ui.fade;
    Runnable open = open(edit, x, y, w, art);
    ui.fill(x, y, w, tall, 7, Look.mix(Look.TILE, Look.TILE_HOT, t));
    Sources.picture(ui, edit.cover, tick(edit), x + 1, y + 1, w - 2, art - 1, 6, -1);
    clickable(ui, edit, x, y, w, tall, open);
    String length = Words.length(edit.duration);
    float lw = ui.width(length, 9) + 8;
    ui.fill(x + w - lw - 5, y + art - 18, lw, 13, 4, 0xC808090C);
    ui.centered(length, x + w - lw / 2 - 5, y + art - 11.5F, 9, Look.TEXT);
    if (t > 0.02F) {
      ui.fade = keep * t;
      dark(ui, id(edit, "more"), "ellipsis", x + w - 22, y + 5, () -> menu(edit, x + w - 22, y + 24)).tip("More");
    }
    ui.fade = keep * tickShown(ui, edit, t, pick);
    tick(ui, edit, x + 6, y + 6, pick);
    ui.fade = keep;
    ui.outline(x, y, w, tall, 7, Look.mix(Look.mix(Look.TILE_EDGE, Look.TILE_EDGE_HOT, t), Look.ACCENT, on));
    float left = x + 8, room = w - 16, under = y + art;
    if (edit.name.equals(renaming)) {
      ui.field(rename, left - 2, under + 4, room + 4, 19, null);
      ui.text(ui.trim(detail(edit), room, 9), left, under + 29, 9, Look.DIM);
      return;
    }
    float ew = ui.buttonWidth("Edit", null) - 4, xw = 24, wide = t > 0.02F ? (ew + xw + 8) * t : 0;
    ui.text(ui.trim("§l" + EditorScreen.named(edit.name), room - wide), left, under + 12, 10, 0xFFEEF2FA);
    ui.text(ui.trim(gone ? T.t("The file of a clip is gone") : detail(edit), room - wide, 9), left, under + 25, 9, gone ? Look.WARN : 0xFF98A2B3);
    if (t <= 0.02F) return;
    ui.fade = keep * t;
    tools(ui, edit, left + room + 3, under + 18, ew, xw, open);
    ui.fade = keep;
  }

  private void tools(Ui ui, ProjectInfo edit, float right, float middle, float ew, float xw, Runnable open) {
    ui.iconButton(id(edit, "render"), "film", right - xw, middle - 11, xw - 1, false, true, Look.SOFT, () -> screen.render(Collections.singletonList(edit))).tip("Render");
    ui.button(id(edit, "open"), "Edit", null, right - xw - 3 - ew, middle - 10, ew, 20, Ui.RAISED, true, open);
  }

  private void row(Ui ui, ProjectInfo edit, float x, float y, float w) {
    boolean pick = picked.contains(edit.name), gone = Sources.item(edit.cover) == null;
    float t = ui.hot(id(edit, "card"), hovering(ui, edit)), on = ui.lit(id(edit, "card"), pick || edit.name.equals(marked)), keep = ui.fade;
    float art = 62, middle = y + ROW / 2, px = x + 28, right = x + w - 8, left = px + art + 10;
    Runnable open = open(edit, px, y + 4, art, ROW - 8);
    ui.fill(x, y, w, ROW, 7, Look.mix(Look.mix(0x00191D24, 0xFF1B2028, t), 0xFF17233A, on));
    clickable(ui, edit, x, y, w, ROW, open);
    tick(ui, edit, x + 7, middle - 7.5F, pick);
    Sources.picture(ui, edit.cover, tick(edit), px, y + 4, art, ROW - 8, 4, -1);
    ui.fade = keep * Math.max(0.25F, t);
    ui.iconButton(id(edit, "more"), "ellipsis", right - 20, middle - 10, 20, false, true, () -> menu(edit, right - 20, middle + 12)).tip("More");
    float ew = ui.buttonWidth("Edit", null, 40), tools = right - 26;
    if (t > 0.02F) {
      ui.fade = keep * t;
      tools(ui, edit, tools, middle, ew, 24, open);
    }
    ui.fade = keep * (1 - t);
    ui.right(Words.length(edit.duration), tools - 4, middle, 9.5F, Look.MUTED);
    ui.fade = keep;
    float room = tools - ew - 40 - left;
    if (edit.name.equals(renaming)) {
      ui.field(rename, left - 6, middle - 11, Math.min(260, room), 22, null);
      return;
    }
    ui.text(ui.trim("§l" + EditorScreen.named(edit.name), room), left, middle - 6, 10, 0xFFEEF2FA);
    ui.text(ui.trim(gone ? T.t("The file of a clip is gone") : detail(edit), room, 9), left, middle + 7, 9, gone ? Look.WARN : 0xFF98A2B3);
  }

  private Zone dark(Ui ui, Object id, String icon, float x, float y, Runnable action) {
    float t = ui.hot(id);
    ui.fill(x, y, 17, 17, 5, Look.mix(0xB808090C, 0xE6262B34, t));
    ui.icon(icon, x + 3, y + 3, 11, Look.mix(0xFFE4E8F0, -1, t * 0.5F));
    return ui.zone(id, x - 1, y - 1, 19, 19).click(() -> {
      Gfx.click();
      action.run();
    });
  }

  private float tickShown(Ui ui, ProjectInfo edit, float t, boolean pick) {
    return Math.max(Math.max(t, ui.ease("edit ticks", 4, picked.isEmpty() ? 0 : 1, Look.SWITCH)), ui.lit(id(edit, "pick"), pick));
  }

  private void tick(Ui ui, ProjectInfo edit, float x, float y, boolean pick) {
    if (ui.fade < 0.02F) return;
    LibraryScreen.box(ui, id(edit, "pick"), x, y, pick, () -> pick(edit, ui.shift));
  }

  private void pick(ProjectInfo edit, boolean range) {
    String last = null;
    for (String name : picked) last = name;
    int a = last == null ? -1 : shown.indexOf(find(last)), b = shown.indexOf(edit);
    if (range && a >= 0) for (int i = Math.min(a, b); i <= Math.max(a, b); i++) picked.add(shown.get(i).name);
    else if (!picked.remove(edit.name)) picked.add(edit.name);
  }

  /**
   * Returns what is picked, in the order it is listed in.
   */
  List<ProjectInfo> chosen() {
    List<ProjectInfo> out = new ArrayList<>();
    for (ProjectInfo one : shown) if (picked.contains(one.name)) out.add(one);
    return out;
  }

  private void menu(ProjectInfo edit, float x, float y) {
    if (!picked.isEmpty() && !picked.contains(edit.name)) picked.clear();
    openMenu = edit.name;
    Ui ui = screen.ui();
    List<ProjectInfo> some = picked.size() > 1 ? chosen() : Collections.singletonList(edit);
    Menu menu = new Menu(screen).least(150);
    menu.item("Edit", "scissors", "Enter", true, open(edit, ui.w / 2 - 80, ui.h / 2 - 45, 160, 90));
    menu.item("Render", "film", null, true, () -> screen.render(some));
    menu.line();
    menu.item("Rename", "pencil", "F2", true, () -> beginRename(edit));
    menu.item("Duplicate", "copy", null, true, () -> duplicate(edit));
    menu.item(picked.contains(edit.name) ? "Unselect" : "Select", "check", null, true, () -> pick(edit, false));
    menu.line();
    menu.danger("Delete", "trash-2", "Del", () -> delete(some));
    screen.open(menu.at(x, y));
  }

  private void duplicate(ProjectInfo edit) {
    Job<?> job = projects.copy(edit.name, edit.name);
    job.onEnd(done -> {
      if (done.error() != null) screen.warn(T.f("Not copied: %s", Words.error(done.error())));
      screen.stale();
    });
  }

  private void beginRename(ProjectInfo edit) {
    renaming = edit.name;
    rename.placeholder("Name");
    rename.text(edit.name);
    screen.ui().focus(rename);
    rename.selectAll();
  }

  private void endRename(String text) {
    String old = renaming, next = LibraryScreen.fileName(text);
    renaming = null;
    if (old == null || text.trim().isEmpty() || next.equals(old)) return;
    ReplayError why = projects.rename(old, next);
    if (why != null) screen.warn(T.f("Not renamed: %s", Words.error(why)));
    else if (picked.remove(old)) picked.add(next);
    screen.stale();
  }

  void delete(List<ProjectInfo> some) {
    if (some.isEmpty()) return;
    String title = some.size() == 1 ? T.f("Delete \"%s\"?", screen.ui().trim(EditorScreen.named(some.get(0).name), 150)) : T.n(some.size(), "Delete %d edit? / Delete %d edits?");
    screen.ask(new Dialog(screen, title, "Your clips and recordings stay.").answer("Cancel", Ui.RAISED, null).answer("Delete", Ui.DANGEROUS, () -> {
      for (ProjectInfo one : some) {
        ReplayError why = projects.delete(one.name);
        if (why != null) screen.warn(T.f("Not deleted: %s", Words.error(why)));
      }
      picked.clear();
      screen.stale();
    }));
  }

  /**
   * @return Whether the key was used.
   */
  boolean key(int key) {
    Ui ui = screen.ui();
    if (ui.ctrl && key == Keyboard.KEY_A) {
      for (ProjectInfo one : shown) picked.add(one.name);
      return true;
    }
    ProjectInfo at = marked == null ? null : find(marked);
    switch (key) {
      case Keyboard.KEY_DELETE:
        delete(!picked.isEmpty() ? chosen() : at == null ? Collections.<ProjectInfo>emptyList() : Collections.singletonList(at));
        return true;
      case Keyboard.KEY_LEFT: mark(-1); return true;
      case Keyboard.KEY_RIGHT: mark(1); return true;
      case Keyboard.KEY_UP: mark(-columns); return true;
      case Keyboard.KEY_DOWN: mark(columns); return true;
      case Keyboard.KEY_F2:
        if (at != null) beginRename(at);
        return true;
      case Keyboard.KEY_RETURN: case Keyboard.KEY_SPACE:
        if (at == null) return true;
        float[] p = place(shown.indexOf(at));
        if (Prefs.data.list) open(at, p[0] + 28, p[1] + 4, 62, ROW - 8).run();
        else open(at, p[0], p[1], cell, tall - INFO).run();
        return true;
      default: return false;
    }
  }

  private void mark(int by) {
    if (shown.isEmpty()) return;
    ProjectInfo now = marked == null ? null : find(marked);
    int at = now == null ? 0 : shown.indexOf(now) + by;
    if (at < 0 || at >= shown.size()) return;
    marked = shown.get(at).name;
    float from = at / columns * (tall + (Prefs.data.list ? 3 : GAP));
    scroll.show(from, from + tall, view);
  }
}
