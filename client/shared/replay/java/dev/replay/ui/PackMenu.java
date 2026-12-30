package dev.replay.ui;

import dev.replay.ui.kit.ClipsScreen;
import dev.replay.ui.kit.Look;
import dev.replay.ui.kit.Popup;
import dev.replay.ui.kit.Scroll;
import dev.replay.ui.kit.TextBox;
import dev.replay.ui.kit.Ui;
import dev.sapphire.text.T;
import dev.sui.sapphire.Gfx;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.lwjgl.input.Keyboard;

/**
 * The player's resource packs with their pictures.
 *
 * <p>Packs in folders are listed under the name of the folder.
 */
final class PackMenu extends Popup {
  interface Picked {
    /**
     * Invoked with the chosen packs, where null is the player's own and an empty list is the game's own.
     */
    void to(List<String> packs);
  }

  private static final float ROW = 20, HEAD = 18, LINE = 7, ICON = 14, SEARCH = 29;
  private static final int MANY = 8;

  private enum Kind { OWN, NONE, PACK, FOLDER, LINE }

  private static final class Row {
    final Kind kind;

    /**
     * The name of the pack or folder.
     */
    final String name;
    final float height;

    Row(Kind kind, String name) {
      this.kind = kind;
      this.name = name;
      height = kind == Kind.FOLDER ? HEAD : kind == Kind.LINE ? LINE : ROW;
    }

    boolean picks() {
      return kind != Kind.FOLDER && kind != Kind.LINE;
    }

    @Override
    public boolean equals(Object other) {
      return other instanceof Row && ((Row) other).kind == kind && ((Row) other).name.equals(name);
    }

    @Override
    public int hashCode() {
      return kind.hashCode() * 31 + name.hashCode();
    }
  }

  private final ClipsScreen screen;
  private final float wide;
  private final Picked picked;

  /**
   * Whether to choose a pack to go on top, which cannot be the player's own or none.
   */
  private final boolean only;
  private final Row chosen;
  private final List<String> names = new ArrayList<>();
  private final TextBox search = new TextBox(64);
  private final Scroll scroll = new Scroll();
  private List<Row> rows;
  private Row marked;
  private float full;
  private boolean opened;

  /**
   * Create a menu.
   *
   * @param now What is ticked.
   * @param without The packs that are not offered.
   */
  PackMenu(ClipsScreen screen, float wide, List<String> now, boolean mixed, boolean only, Collection<String> without, Picked picked) {
    this.screen = screen;
    this.wide = Math.max(220, wide);
    this.only = only;
    this.picked = picked;
    PackNames.all().refresh();
    names.addAll(PackNames.all().names());
    names.removeAll(without);
    String found = now == null || now.isEmpty() ? null : PackNames.all().find(now.get(0));
    chosen = mixed || only ? null : now == null ? new Row(Kind.OWN, "") : now.isEmpty() ? new Row(Kind.NONE, "")
        : found == null ? null : new Row(Kind.PACK, found);
    search.placeholder("Search packs");
    search.typing = text -> {
      list();
      scroll.jump(0);
      marked = null;
      if (!text.isEmpty()) for (Row row : rows) if (marked == null && row.picks()) marked = row;
    };
    list();
    full = content();
  }

  private boolean searches() {
    return names.size() > MANY;
  }

  private void list() {
    String wanted = search.text().trim().toLowerCase(Locale.ROOT);
    rows = new ArrayList<>();
    if (!only && wanted.isEmpty()) {
      rows.add(new Row(Kind.OWN, ""));
      rows.add(new Row(Kind.NONE, ""));
    }
    Map<String, List<String>> folders = new LinkedHashMap<>();
    folders.put("", new ArrayList<>());
    for (String name : names) {
      if (!wanted.isEmpty() && !name.toLowerCase(Locale.ROOT).contains(wanted) && !PackNames.clean(name).toLowerCase(Locale.ROOT).contains(wanted)) continue;
      folders.computeIfAbsent(PackNames.folder(name), folder -> new ArrayList<>()).add(name);
    }
    folders.forEach((folder, packs) -> {
      if (packs.isEmpty()) return;
      if (!folder.isEmpty()) rows.add(new Row(Kind.FOLDER, folder));
      else if (!rows.isEmpty()) rows.add(new Row(Kind.LINE, ""));
      for (String pack : packs) rows.add(new Row(Kind.PACK, pack));
    });
  }

  private float content() {
    float sum = 0;
    for (Row row : rows) sum += row.height;
    return Math.max(sum, ROW);
  }

  private float top() {
    return searches() ? SEARCH : 4;
  }

  @Override
  protected float width(Ui ui) {
    return Math.min(wide, ui.w - 10);
  }

  /**
   * Returns the height of the whole list, which stays the same while it is searched.
   */
  @Override
  protected float height(Ui ui) {
    return Math.min(full + top() + 4, Math.min(230, ui.h - 24));
  }

  private float place(Row wanted) {
    float at = 0;
    for (Row row : rows) {
      if (row.equals(wanted)) return at;
      at += row.height;
    }
    return -1;
  }

  @Override
  protected void draw(Ui ui, float x, float y) {
    float mw = width(ui), mh = height(ui), listTop = y + top(), listHeight = mh - top() - 4;
    scroll.step(ui, content(), listHeight);
    if (!opened) {
      opened = true;
      float at = chosen == null ? -1 : place(chosen);
      if (at >= 0) scroll.jump(Math.max(0, Math.min(scroll.max, at + ROW / 2 - listHeight / 2)));
      if (searches()) ui.focus(search);
    }
    ui.zone(this, x, y, mw, mh).wheel(n -> scroll.by(-n * 40));
    if (searches()) {
      ui.field(search, x + 5, y + 5, mw - 10, 21, "search");
      // this makes the caret blink
      ui.moving(0.1F);
    }
    ui.clip(x, listTop, mw, listHeight);
    float top = listTop - scroll.at;
    for (Row row : rows) {
      if (top > listTop - ROW && top < listTop + listHeight) row(ui, row, x, top, mw);
      top += row.height;
    }
    if (rows.isEmpty()) ui.centered("No packs found", x + mw / 2, listTop + ROW / 2, 10, Look.MUTED);
    ui.unclip();
    ui.edges(scroll, x + 1, listTop, mw - 2, listHeight, Look.POPUP);
    ui.scrollbar(scroll, x + mw - 5, listTop + 1, listHeight - 2, content());
  }

  private void row(Ui ui, Row row, float x, float top, float mw) {
    if (row.kind == Kind.LINE) {
      ui.rect(x + 8, top + LINE / 2, mw - 16, ui.px, 0x1CFFFFFF);
      return;
    }
    if (row.kind == Kind.FOLDER) {
      ui.text(ui.trim(T.raw(row.name.replace("/", " / ")), mw - 24, 9), x + 9, top + HEAD / 2 + 1, 9, Look.HEADING);
      return;
    }
    Object id = Ui.key("pack row", row);
    boolean ticked = row.equals(chosen);
    float t = Math.max(ui.hot(id), ui.lit(id, row.equals(marked))), cy = top + ROW / 2;
    ui.fill(x + 4, top, mw - 8, ROW, 5, Look.mix(Look.CLEAR, 0x12FFFFFF, t));
    int color = ticked ? 0xFFA9CEFF : Look.mix(Look.SOFT, -1, t);
    float left = x + 9;
    if (row.kind == Kind.OWN) ui.icon("package", left + 1, cy - (ICON - 2) / 2, ICON - 2, Look.mix(Look.MUTED, -1, t));
    else PackNames.icon(ui, row.kind == Kind.NONE ? null : row.name, left, cy - ICON / 2, ICON);
    String text = row.kind == Kind.OWN ? T.t("Your current packs") : row.kind == Kind.NONE ? T.t("Minecraft default") : PackNames.shown(row.name);
    ui.text(ui.trim(text, mw - 9 - ICON - 7 - (ticked ? 27 : 14)), left + ICON + 7, cy, color);
    if (ticked) ui.icon("check", x + mw - 21, cy - 5, 10, 0xFFA9CEFF);
    ui.zone(id, x + 4, top, mw - 8, ROW).click(() -> pick(row)).wheel(n -> scroll.by(-n * 40));
    if (ui.over(id) && !row.equals(marked)) marked = null;
  }

  private void pick(Row row) {
    Gfx.click();
    screen.closePopup();
    picked.to(row.kind == Kind.OWN ? null : row.kind == Kind.NONE ? Collections.emptyList() : Collections.singletonList(row.name));
  }

  @Override
  protected boolean before(Ui ui, int key) {
    if (key == Keyboard.KEY_ESCAPE) {
      screen.closePopup();
      return true;
    }
    if (key == Keyboard.KEY_DOWN || key == Keyboard.KEY_UP) {
      int step = key == Keyboard.KEY_DOWN ? 1 : -1, at = marked == null ? -1 : rows.indexOf(marked);
      if (at < 0) at = marked == null && chosen != null && rows.contains(chosen) ? rows.indexOf(chosen) : step > 0 ? -1 : rows.size();
      for (int i = 0; i < rows.size(); i++) {
        at = Math.floorMod(at + step, rows.size());
        if (rows.get(at).picks()) break;
      }
      if (rows.isEmpty() || !rows.get(at).picks()) return true;
      marked = rows.get(at);
      float top = place(marked);
      scroll.show(at <= 1 ? 0 : top, top + ROW, height(ui) - top() - 4);
      return true;
    }
    if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) {
      if (marked != null && rows.contains(marked)) pick(marked);
      return true;
    }
    return false;
  }

  @Override
  protected boolean key(Ui ui, char typed, int key) {
    if (before(ui, key)) return true;
    if (!searches() || typed < ' ' || typed == 127) return false;
    // typing always searches
    ui.focus(search);
    search.key(typed, key, ui.ctrl && !ui.alt, ui.shift);
    return true;
  }
}
