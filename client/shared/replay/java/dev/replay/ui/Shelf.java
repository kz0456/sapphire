package dev.replay.ui;

import dev.sapphire.text.T;
import dev.replay.api.LibraryItem;
import dev.replay.api.LibraryItem.Kind;
import dev.replay.api.Replays;
import dev.replay.ui.kit.Look;
import dev.replay.ui.kit.Scroll;
import dev.replay.ui.kit.TextBox;
import dev.replay.ui.kit.Ui;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The library beside the preview.
 *
 * <p>An item goes on the timeline with a click on the plus, a double click or a drag.
 */
final class Shelf {
  private static final float ROW = 40;
  private static final String[] TABS = {"All", "Full", "Clips", "Fav."};

  private final EditorScreen screen;
  private final Desk desk;
  private final Timeline line;
  private final TextBox search = new TextBox(60).placeholder("Search");
  private final Scroll scroll = new Scroll();
  private int tab;
  private LibraryItem carried;

  Shelf(EditorScreen screen, Desk desk, Timeline line) {
    this.screen = screen;
    this.desk = desk;
    this.line = line;
  }

  private boolean fits(LibraryItem item) {
    if (!item.playable() || tab == 1 && item.kind != Kind.RECORDING || tab == 2 && item.kind != Kind.CLIP || tab == 3 && !item.favourite) return false;
    String query = search.text().trim().toLowerCase(Locale.ROOT);
    return query.isEmpty() || T.fold(Sources.title(item) + " " + Words.server(item.server) + " " + Words.dayName(item.createdMillis)).contains(T.fold(query));
  }

  void draw(Ui ui, float x, float y, float w, float h) {
    ui.text("§lLibrary", x + 12, y + 17, 11, Look.TEXT);
    ui.iconButton("shelf x", "x", x + w - 28, y + 7, 20, false, true, () -> screen.shelf(false)).tip("Close the library");
    ui.field(search, x + 10, y + 32, w - 20, 21, "search");
    ui.segments("shelf tabs", TABS, tab, x + 10, y + 58, w - 20, 19, i -> {
      tab = i;
      scroll.jump(0);
    });
    float top = y + 84, height = h - 84;
    List<LibraryItem> items = new ArrayList<>();
    for (LibraryItem item : Replays.engine().library().items()) if (fits(item)) items.add(item);
    if (items.isEmpty()) {
      ui.centered(Replays.engine().library().items().isEmpty() ? "No clips yet" : "Nothing matches", x + w / 2, top + 30, 10, Look.DIM);
      return;
    }
    ui.zone("shelf list", x, top, w, height).wheel(n -> scroll.by(-n * 80));
    scroll.step(ui, items.size() * ROW + 6, height);
    ui.clip(x, top, w, height);
    int first = Math.max(0, (int) (scroll.at / ROW)), last = Math.min(items.size(), (int) ((scroll.at + height) / ROW) + 1);
    for (int i = first; i < last; i++) row(ui, items.get(i), x + 6, top + i * ROW - scroll.at, w - 12);
    ui.unclip();
    ui.edges(scroll, x + 1, top, w - 2, height, Look.PANEL);
    ui.scrollbar(scroll, x + w - 5, top + 2, height - 6, items.size() * ROW + 6);
  }

  private void row(Ui ui, LibraryItem item, float x, float y, float w) {
    Object id = Ui.key("shelf", item.id), plus = Ui.key(id, "plus");
    float t = Math.max(ui.hot(id), ui.hot(plus)), h = ROW - 4;
    ui.fill(x, y, w, h, 6, Look.mix(Look.CLEAR, 0xFF202630, t));
    Sources.picture(ui, item.id, item.thumbnailTick, x + 4, y + 4, 50, 28, 4, -1);
    ui.zone(id, x, y, w, h).wheel(n -> scroll.by(-n * 80)).tip(Sources.shown(item)).doubleClick(() -> screen.add(item, -1)).drag((dx, dy, done) -> {
      if (screen.dialog() != null) return;
      carried = item;
      boolean over = line.carry(dx, dy, item.endTick - item.startTick);
      if (!done) return;
      carried = null;
      int slot = line.drop();
      if (over && slot >= 0) screen.add(item, slot);
    });
    float room = w - 62 - 24;
    ui.text(ui.trim(T.raw(Words.brief(item, Sources.hits(item))), room, 9.5F), x + 60, y + 12, 9.5F, Look.SOFT);
    String detail = Words.length(item.endTick - item.startTick) + "  \u00B7  " + Words.server(item.server);
    float star = item.favourite ? 12 : 0;
    if (star > 0) ui.icon("star-filled", x + 60, y + 19.5F, 9, 0xFFFFD166);
    ui.text(ui.trim(detail, room - star, 9), x + 60 + star, y + 24, 9, Look.DIM);
    ui.iconButton(plus, "plus", x + w - 24, y + 8, 20, false, true, () -> screen.add(item, -1)).tip("Add to the end of the timeline");
  }

  /**
   * Leave the dragged item in the library, which is what Escape does.
   */
  void putBack() {
    carried = null;
    line.drop();
  }

  /**
   * Draw what is being carried to the timeline over everything else.
   */
  void ghost(Ui ui) {
    float t = ui.ease("ghost", 4, carried == null ? 0 : 1, Look.SWITCH, 0);
    if (carried == null || t < 0.01F) return;
    ui.fade = t * 0.92F;
    float w = 84, x = ui.mx - w / 2, y = ui.my - 24;
    ui.fill(x - 2, y - 2, w + 4, 51, 7, Look.ACCENT);
    Sources.picture(ui, carried.id, carried.thumbnailTick, x, y, w, 47, 5, -1);
    ui.fade = 1;
  }

}
