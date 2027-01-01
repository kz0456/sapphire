package dev.replay.ui;

import dev.sui.gui.Emblem;
import dev.sui.gui.ScreenFade;
import dev.sui.gui.Swell;
import dev.sapphire.text.T;
import dev.replay.api.Edits;
import dev.replay.api.EngineListener;
import dev.replay.api.Highlight;
import dev.replay.api.HighlightKind;
import dev.replay.api.Library;
import dev.replay.api.LibraryItem;
import dev.replay.api.LibraryItem.Kind;
import dev.replay.api.PlayerSession;
import dev.replay.api.Project;
import dev.replay.api.ProjectInfo;
import dev.replay.api.ReplayError;
import dev.replay.api.Replays;
import dev.replay.api.SourceDetails;
import dev.replay.api.SourceId;
import dev.replay.ui.kit.ClipsScreen;
import dev.replay.ui.kit.Dialog;
import dev.replay.ui.kit.Look;
import dev.replay.ui.kit.Menu;
import dev.replay.ui.kit.Scroll;
import dev.replay.ui.kit.TextBox;
import dev.replay.ui.kit.Ui;
import dev.replay.ui.kit.Zone;
import dev.sui.feature.Features;
import dev.sui.feature.clips.ClipsModule;
import dev.sui.gui.MenuPanorama;
import dev.sui.sapphire.Gfx;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Keyboard;

/**
 * Shows every clip and recording to watch, edit, export and tidy up.
 */
public final class LibraryScreen extends ClipsScreen implements EngineListener {
  private static final float MARGIN = 13, HEADER = 46, GAP = 8, INFO = 36, ROW = 42, HEADING = 26;
  private static final String[] TABS = {"All", "Recordings", "Clips", "Favorites", "Edits"};
  private static final int EDITS = 4;
  private static final String[] FILTERS = {"Combos", "Kills", "Beds", "Manual"};

  private final GuiScreen from;
  private final Library library = Replays.engine().library();
  private final TextBox search = new TextBox(60).placeholder("Search");
  private final TextBox rename = new TextBox(64);
  private final Scroll scroll = new Scroll();
  private final Set<SourceId> picked = new LinkedHashSet<>();

  /**
   * What the list shows, which is items along with a {@link String} for each heading.
   */
  private final List<Object> shown = new ArrayList<>();
  private final List<float[]> places = new ArrayList<>();
  private List<LibraryItem> matching = Collections.emptyList();
  private float placedWidth, content;
  private boolean stale = true, reading;
  private int tab, tabFrom, filter = -1, columns = 1;
  private String server;
  private SourceId renaming, marked, openMenu;
  private long pageAt, closingAt;
  private GuiScreen next;
  private final QuickExport export = new QuickExport(this);
  private final SavedEdits edits = new SavedEdits(this);

  /**
   * The page that makes several videos, or null while the list is shown.
   */
  private RenderPage render;

  LibraryScreen(GuiScreen from) {
    this.from = from;
    search.typing = text -> {
      if (!making()) render = null;
      stale();
    };
    rename.commit = text -> endRename(text);
    rename.cancel = () -> renaming = null;
  }

  @Override
  public void initGui() {
    super.initGui();
    Prefs.load();
    Prefs.data.unseen = false;
    Prefs.save();
    Replays.engine().removeListener(this);
    Replays.engine().addListener(this);
    if (Away.inWorld()) Away.joined();
    reading = library.items().isEmpty();
    library.refresh().onEnd(job -> {
      reading = false;
      stale();
    });
    closingAt = 0;
    next = null;
    stale();
  }

  @Override
  protected float[] panel() {
    return openedAt == 0 || closingAt != 0 ? null : new float[] {MARGIN, MARGIN, ui.w - 2 * MARGIN, ui.h - 2 * MARGIN};
  }

  @Override
  public void onGuiClosed() {
    super.onGuiClosed();
    // it animates in again when returning from the editor or the player
    openedAt = 0;
    Replays.engine().removeListener(this);
    if (render != null) render.release();
  }

  @Override
  public void libraryChanged() {
    Sources.changed();
    stale();
  }

  void stale() {
    stale = true;
    ui.moving(0.3F);
  }

  private boolean fits(LibraryItem item) {
    if (tab == 1 && item.kind != Kind.RECORDING || tab == 2 && item.kind != Kind.CLIP || tab == 3 && !item.favourite) return false;
    if (server != null && !server.equals(Words.server(item.server))) return false;
    if (tab != 1 && filter >= 0) {
      boolean combo = item.highlights.containsKey(HighlightKind.COMBO), kill = item.highlights.containsKey(HighlightKind.KILL)
          || item.highlights.containsKey(HighlightKind.FINAL_KILL), bed = item.highlights.containsKey(HighlightKind.BED);
      if (item.kind != Kind.CLIP) return false;
      if (filter == 0 && !combo || filter == 1 && !kill || filter == 2 && !bed || filter == 3 && (combo || kill || bed)) return false;
    }
    String query = search.text().trim().toLowerCase(Locale.ROOT);
    if (query.isEmpty()) return true;
    String all = T.fold(Sources.title(item) + " " + Words.highlights(item.highlights, 0) + " " + item.server + " " + Words.server(item.server) + " "
        + Words.dayName(item.createdMillis) + " " + (item.kind == Kind.CLIP ? "clip " + T.t("Clip") : "recording " + T.in("clips", "Recording")));
    for (String word : T.fold(query).split("\\s+")) if (!all.contains(word)) return false;
    return true;
  }

  private void sort(List<LibraryItem> items) {
    if (Prefs.data.sort.equals("LONG")) items.sort(Comparator.comparingInt(i -> i.startTick - i.endTick));
    else if (Prefs.data.sort.equals("LARGE")) items.sort(Comparator.comparingLong(i -> -i.bytes));
  }

  private void arrange(float width) {
    if (!stale && placedWidth == width) return;
    if (stale) {
      List<LibraryItem> fitting = new ArrayList<>();
      for (LibraryItem item : library.items()) if (fits(item)) fitting.add(item);
      sort(fitting);
      matching = fitting;
      picked.removeIf(id -> library.find(id) == null);
      edits.update(search.text());
    }
    stale = false;
    placedWidth = width;
    shown.clear();
    places.clear();
    boolean list = Prefs.data.list, days = Prefs.data.sort.equals("NEW");
    columns = list ? 1 : Math.max(2, (int) ((width + GAP) / (176 + GAP)));
    float cell = (width - GAP * (columns - 1)) / columns, tall = list ? ROW : cell * 9 / 16 + INFO, y = 0;
    int column = 0, day = Integer.MIN_VALUE;
    for (LibraryItem item : matching) {
      int its = Words.day(item.createdMillis);
      if (days && its != day) {
        if (column > 0) y += tall + GAP;
        column = 0;
        day = its;
        shown.add(Words.dayName(item.createdMillis));
        places.add(new float[] {0, y, width, HEADING - 6});
        y += HEADING - (y == 0 ? 6 : 0);
      }
      shown.add(item);
      places.add(new float[] {column * (cell + GAP), y, cell, tall});
      if (++column == columns) {
        column = 0;
        y += tall + (list ? 3 : GAP);
      }
    }
    content = column > 0 ? y + tall : Math.max(0, y - (list ? 3 : GAP));
  }

  @Override
  protected void backdrop(float partialTicks) {
    if (!Away.inWorld()) MenuPanorama.draw(width, height, partialTicks);
  }

  @Override
  public void updateScreen() {
    if (!Away.inWorld()) MenuPanorama.tick();
  }

  private long openedAt;

  @Override
  protected void paint() {
    // the previous screen melts away over this one, so everything is already drawn underneath. the background would
    // shine through otherwise
    boolean arrives = openedAt == 0;
    if (arrives) openedAt = ui.began - (cameFrom == null && ScreenFade.running() ? 2_000_000_000L : 0);
    // it is scrolled out of view
    if (ui.focus() != rename) renaming = null;
    if (closingAt != 0 && ui.since(closingAt, Look.CLOSE) >= 1) {
      closingAt = 0;
      GuiScreen to = next;
      PlayerSession left = Replays.engine().player().session();
      if (left == null) mc.displayGuiScreen(to);
      else left.close(() -> mc.displayGuiScreen(to));
      return;
    }
    float open = Look.settle(ui.since(openedAt, Look.OPEN)), leave = closingAt == 0 ? 0 : ui.since(closingAt, Look.CLOSE);
    float seen = open * (1 - leave);
    double unit = 1 / ui.px;
    double[] whole = {MARGIN * unit, MARGIN * unit, (ui.w - MARGIN) * unit, (ui.h - MARGIN) * unit};
    if (closingAt != 0) Emblem.at("closed", Emblem.Kind.NONE, mc.displayWidth / 2.0, mc.displayHeight / 2.0, 0, false);
    else if (arrives || ScreenFade.running()) emblem();
    if (arrives) {
      arrives = false;
      swells = cameFrom == null && Emblem.flying();
      if (swells) swell.open(whole, unit / 1.867);
      else if (cameFrom != null)
        swell.follow(new double[] {cameFrom[0] * unit, cameFrom[1] * unit, (cameFrom[0] + cameFrom[2]) * unit, (cameFrom[1] + cameFrom[3]) * unit}, whole, unit / 1.867);
    }
    boolean moves = swell.moving() && (swells || cameFrom != null);
    if (cameFrom != null && !moves) cameFrom = null;
    float[] before = cameFrom;
    ui.rect(0, 0, ui.w, ui.h, Math.round(0xA8 * (before == null ? seen : 1 - leave)) << 24 | 0x08090C);
    // the last screen stays behind a panel that swells out of the logo
    boolean shaped = swells && swell.shaped();
    if (shaped) shaped = behind();
    float solid = before != null ? 1 - leave : swells ? swell.shown() * (1 - leave) : seen;
    if (swells) seen = solid;
    ui.fade = solid;
    ui.live = closingAt == 0;
    float x = MARGIN, y = MARGIN + ui.snap((before == null && !swells ? (1 - open) * 8 : 0) + leave * 4), w = ui.w - 2 * MARGIN, h = ui.h - 2 * MARGIN;
    ui.zone("page", 0, 0, ui.w, ui.h).click(() -> marked = null);
    // when coming from the menu, the panel grows out of the menu's
    float[] at = {x, y, w, h};
    double[] edges = swell.edges(whole);
    if (moves) {
      // it may bounce past its place, and what it has not reached yet is cut off below
      float[] to = {x, y, x + w, y + h};
      for (int i = 0; i < 4; i++) {
        at[i] = (float) edges[i] * ui.px;
        if (shaped) at[i] = i < 2 ? Math.min(at[i], to[i]) : Math.max(at[i], to[i]);
        at[i] = ui.snap(at[i]) - (i > 1 ? at[i - 2] : 0);
      }
    }
    ui.fill(at[0], at[1], at[2], at[3], 12, Look.PANEL);
    ui.fill(at[0], at[1], at[2], HEADER, 12, Look.HEADER);
    ui.rect(at[0], at[1] + HEADER - 12, at[2], 12, Look.HEADER);
    ui.outline(at[0], at[1], at[2], at[3], 12, Look.OUTLINE);
    ui.rect(at[0] + 1, at[1] + HEADER - 1, at[2] - 2, 1, Look.LINE);
    if (before != null) {
      double[] last = {before[0] * unit, before[1] * unit, (before[0] + before[2]) * unit, (before[1] + before[3]) * unit};
      seen *= ScreenFade.within(this, Swell.shared(edges, last));
      ui.clip(at[0] + 1, at[1] + 1, at[2] - 2, at[3] - 2);
    }
    ui.fade = seen;
    header(x, y, w);
    float left = x + MARGIN, wide = w - 2 * MARGIN, top = y + HEADER;
    float listTop = top + 43, listHeight = y + h - MARGIN - listTop, listBottom = listTop + listHeight;
    if (render != null) {
      ui.fade = seen * Look.settle(ui.since(pageAt, Look.PAGE));
      render.draw(ui, left, top + 10, wide, y + h - MARGIN - top - 10, x + w);
      ui.fade = seen;
      export.draw(ui, x + w - MARGIN - 212, listBottom);
      ui.fade = seen;
      if (before != null) ui.unclip();
      rim(shaped, edges, solid);
      return;
    }
    bar(left, top + 10, wide);
    float arrive = Look.settle(ui.since(pageAt, Look.PAGE)), slide = ui.snap((1 - arrive) * 10 * Integer.signum(tab - tabFrom));
    ui.fade = seen * arrive;
    float bar = ui.ease("pick bar", 4, picks() == 0 ? 0 : 1, Look.GLIDE);
    list(left + slide, listTop, wide, listHeight, bar * 38);
    ui.fade = seen;
    if (bar > 0.01F) pickBar(left, listBottom, wide, bar);
    ui.fade = seen;
    export.draw(ui, x + w - MARGIN, listBottom - bar * 38);
    ui.fade = seen;
    if (before != null) ui.unclip();
    rim(shaped, edges, solid);
  }

  /**
   * The edges of the panel while it opens, and whether it comes out of the logo.
   */
  private final Swell swell = new Swell(22.4);
  private boolean swells;

  private void rim(boolean shaped, double[] edges, float solid) {
    if (shaped) swell.trim(edges, Look.OUTLINE & 0xFFFFFF, solid * (Look.OUTLINE >>> 24) / 255F);
    if (swell.moving()) swell.light(edges);
  }

  /**
   * Tell the logo that it is the camera in the header here.
   *
   * @return Whether it rests there.
   */
  private boolean emblem() {
    double unit = 1 / ui.px;
    return Emblem.at("clips", Emblem.Kind.CAMERA, (MARGIN + 22) * unit, (MARGIN + HEADER / 2) * unit, 18 * unit, false);
  }

  private void header(float x, float y, float w) {
    float middle = y + HEADER / 2, at = x + 13;
    if (closingAt == 0 && emblem()) {
      Emblem.beneath();
      ui.icon("video", at, middle - 9, 18, Look.ACCENT_SOFT);
    }
    ui.text("§lClips", at + 25, middle, 13, -1);
    at += 25 + ui.width("§lClips", 13) + 14;
    float[] left = new float[TABS.length], wide = new float[TABS.length];
    for (int i = 0; i < TABS.length; i++) {
      left[i] = at;
      wide[i] = ui.width("§l" + TABS[i], 11) + 16;
      at += wide[i] + 2;
    }
    ui.fill(ui.ease("tab", 4, left[tab], Look.GLIDE), middle - 10, ui.ease("tab", 5, wide[tab], Look.GLIDE), 20, 5, 0xFF252B36);
    for (int i = 0; i < TABS.length; i++) {
      final int index = i;
      Object id = Ui.key("tab", i);
      float hover = ui.hot(id), t = Math.max(hover, ui.lit(id, i == tab));
      if (i != tab) ui.fill(left[i], middle - 10, wide[i], 20, 5, Look.mix(Look.CLEAR, 0x0DFFFFFF, hover));
      ui.centered("§l" + TABS[i], left[i] + wide[i] / 2, middle, 11, Look.mix(0xFFAFB9CC, -1, t));
      ui.zone(id, left[i], middle - 12, wide[i], 24).enabled(!making()).click(() -> tab(index));
    }
    float right = x + w - 34;
    float t = ui.hot("close");
    ui.fill(right + 8.5F, middle - 8.5F, 17, 17, 5, Look.mix(Look.CLEAR, 0x14FFFFFF, t));
    ui.icon("x", right + 11, middle - 6, 12, Look.mix(Look.MUTED, -1, t));
    ui.zone("close", right, y, 34, HEADER).click(this::leave);
    float field = Math.max(70, Math.min(160, right - at - 100));
    right -= field + 2;
    ui.field(search, right, middle - 12, field, 24, "search");
    String away = Away.server();
    if (away != null) {
      float room = right - at - 12;
      String label = ui.width(T.f("Rejoin %s", away)) + 34 > room - 30 ? "Rejoin" : T.f("Rejoin %s", away);
      float bw = ui.buttonWidth(label, "log-out");
      right -= bw + 6;
      ui.button("rejoin", label, "log-out", right, middle - 12, bw, 24, Ui.PRIMARY, !working(), Away::rejoin).tip(T.f("Join %s again", away));
    }
    boolean narrow = right - at < 74;
    float bw = narrow ? 24 : ui.buttonWidth("Editor", "scissors");
    right -= bw + 6;
    ui.button("editor", narrow ? "" : "Editor", "scissors", right, middle - 12, bw, 24, Ui.RAISED, !working(),
        () -> Away.leaveTo(this, "edit", () -> go(EditorScreen.last(this)))).tip("Open the editor with your last project");
  }

  private void tab(int index) {
    if (index == tab && render == null) return;
    Gfx.click();
    render = null;
    tabFrom = tab;
    tab = index;
    pageAt = ui.now;
    picked.clear();
    edits.picked.clear();
    edits.toTop();
    scroll.jump(0);
    stale();
  }

  private boolean making() {
    return render != null && render.batch.busy();
  }

  private int picks() {
    return tab == EDITS ? edits.picked.size() : picked.size();
  }

  /**
   * Show the tab with everything that was edited, when this opens the next time.
   */
  void showEdits() {
    tab = tabFrom = EDITS;
    picked.clear();
    render = null;
  }

  /**
   * Open the page that makes a video of each edit, or one of all.
   */
  void render(List<ProjectInfo> some) {
    Batch batch = new Batch(this);
    for (ProjectInfo one : some) {
      LibraryItem item = Sources.item(one.cover);
      batch.add(one.name, one.cover, item == null ? one.coverTick : item.thumbnailTick);
    }
    render(batch);
  }

  private void render(Batch batch) {
    if (batch.entries.isEmpty()) return;
    if (working()) {
      warn("Wait for the export, or cancel it");
      return;
    }
    render = new RenderPage(this, batch, () -> {
      render = null;
      pageAt = ui.now;
      tabFrom = tab;
      stale();
    });
    pageAt = ui.now;
  }

  private void bar(float x, float y, float w) {
    float at = x, h = 24;
    if (tab != 1 && tab != EDITS) {
      at -= 7;
      for (int i = 0; i < FILTERS.length; i++) {
        final int index = i;
        Object id = Ui.key("filter", i);
        float bw = ui.width(FILTERS[i]) + 14, t = ui.hot(id), on = ui.lit(id, filter == i);
        ui.fill(at, y + 2, bw, h - 4, 5, Look.mix(Look.mix(Look.CLEAR, 0xFF20242C, t), 0xFF1C3458, on));
        ui.centered(FILTERS[i], at + bw / 2, y + h / 2, 10, Look.mix(Look.mix(0xFFAFB9CC, -1, t), 0xFFA9CEFF, on));
        ui.zone(id, at, y, bw, h).click(() -> {
          Gfx.click();
          filter = filter == index ? -1 : index;
          scroll.jump(0);
          stale();
        });
        at += bw + 3;
      }
      at += 6;
    }
    float right = x + w;
    boolean list = Prefs.data.list;
    ui.fill(right - 47, y, 47, h, 6, 0xFF0C0E12);
    ui.fill(right - 47 + 2 + ui.ease("view", 4, list ? 1 : 0, Look.GLIDE) * 22, y + 2, 21, 20, 5, 0xFF212731);
    for (int i = 0; i < 2; i++) {
      final boolean lists = i == 1;
      Object id = i == 0 ? "grid" : "list";
      float t = Math.max(ui.hot(id), ui.lit(id, list == lists));
      ui.icon(i == 0 ? "layout-grid" : "list", right - 47 + 6.5F + i * 22, y + 6, 12, Look.mix(Look.DIM, -1, t));
      ui.zone(id, right - 46 + i * 23, y, 23, h).tip(lists ? "List" : "Grid").click(() -> {
        if (Prefs.data.list == lists) return;
        Gfx.click();
        Prefs.data.list = lists;
        Prefs.save();
        pageAt = ui.now;
        tabFrom = tab;
        scroll.jump(0);
        stale();
      });
    }
    right -= 75;
    float folders = right;
    ui.iconButton("folders", "folder", folders + 2, y + 2, 20, false, true, () -> open(Folders.clipsMenu(this).underRight(x + w, y, y + h))).tip("Where clips and recordings are saved");
    right -= 4;
    String sort = Prefs.data.sort.equals("LONG") ? "Longest" : Prefs.data.sort.equals("LARGE") && tab != EDITS ? "Largest" : "Newest";
    float sortWide = 78;
    for (String way : new String[] {"Newest", "Longest", "Largest"}) sortWide = Math.max(sortWide, (float) Math.ceil(ui.width(way)) + 25);
    right -= sortWide;
    float left = right;
    ui.picker("sort", sort, left, y, sortWide, h, () -> {
      Menu menu = new Menu(this).least(96);
      String[][] ways = {{"NEW", "Newest"}, {"LONG", "Longest"}, {"LARGE", "Largest"}};
      for (String[] way : ways) if (tab != EDITS || !way[0].equals("LARGE")) menu.pick(way[1], Prefs.data.sort.equals(way[0]), () -> {
        Prefs.data.sort = way[0];
        Prefs.save();
        scroll.jump(0);
        stale();
      });
      open(menu.under(left, y, y + h));
    });
    TreeSet<String> servers = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
    for (LibraryItem item : library.items()) servers.add(Words.server(item.server));
    if (tab != EDITS && (servers.size() > 1 || server != null)) {
      float bw = Math.min(130, Math.max(80, right - at - 100));
      right -= bw + 5;
      float serverLeft = right;
      ui.picker("server", server == null ? "All servers" : server, serverLeft, y, bw, h, () -> {
        Menu menu = new Menu(this).least(bw);
        menu.pick("All servers", server == null, () -> server(null));
        for (String one : servers) menu.pick(one, one.equals(server), () -> server(one));
        open(menu.under(serverLeft, y, y + h));
      });
    }
    String total = tab == EDITS ? edits.count() == 0 ? "" : T.n(edits.count(), "%d edit / %d edits") : matching.isEmpty() ? "" : T.n(matching.size(), "%d item / %d items") + ", " + Words.bytes(bytes(matching));
    if (right - at > ui.width(total, 9.5F) + 8) ui.text(total, at, y + h / 2, 9.5F, Look.DIM);
  }

  private void server(String name) {
    server = name;
    scroll.jump(0);
    stale();
  }

  private static long bytes(List<LibraryItem> items) {
    long sum = 0;
    for (LibraryItem item : items) sum += item.bytes;
    return sum;
  }

  private void list(float x, float y, float w, float h, float below) {
    arrange(w);
    if (tab == EDITS) {
      if (edits.count() == 0) empty(x, y, w, h);
      else edits.list(ui, x, y, w, h, below);
      return;
    }
    float keep = ui.fade, view = h - below;
    scroll.step(ui, content, view);
    ui.zone("list area", x, y, w, h).wheel(n -> scroll.by(-n * (Prefs.data.list ? 90 : 120))).click(() -> marked = null);
    if (matching.isEmpty()) {
      empty(x, y, w, h);
      return;
    }
    ui.clip(x - 2, y - 1, w + 4, view + 2);
    int entering = 0;
    for (int i = 0; i < shown.size(); i++) {
      float[] p = places.get(i);
      float top = y + p[1] - scroll.at;
      if (top + p[3] < y || top > y + view) continue;
      Object one = shown.get(i);
      float arrive = openedAt == 0 ? 1 : Look.settle(((ui.now - openedAt) / 1.0e9F - Math.min(14, entering++) * Look.STAGGER) / Look.ENTER);
      if (arrive < 1) ui.moving(0.05F);
      ui.fade = keep * arrive;
      top = ui.snap(top + (1 - arrive) * 6);
      if (one instanceof String) ui.text("§l" + one, x, top + HEADING / 2 - 4, 10, Look.HEADING);
      else if (Prefs.data.list) row((LibraryItem) one, x, top, w, p[3]);
      else card((LibraryItem) one, x + p[0], top, p[2], p[3]);
    }
    ui.fade = keep;
    ui.unclip();
    ui.edges(scroll, x - 2, y - 1, w + 4, view + 2, Look.PANEL);
    ui.scrollbar(scroll, x + w + 5, y, view, content);
  }

  /**
   * Act on an item.
   *
   * <p>Remembers where its picture is, so that the preview of the editor can grow out of it.
   */
  private Runnable act(LibraryItem item, boolean edit, float x, float y, float w, float h) {
    float[] at = {x / ui.w, y / ui.h, w / ui.w, h / ui.h};
    return () -> {
      if (export.running()) {
        warn("Wait for the export, or cancel it");
        return;
      }
      Away.leaveTo(this, edit ? "edit" : "play", () -> go(edit ? EditorScreen.of(this, item, at) : new WatchScreen(this, item, at)));
    };
  }

  private void card(LibraryItem item, float x, float y, float w, float h) {
    float art = h - INFO;
    boolean usable = item.playable(), pick = picked.contains(item.id), hover = hovering(item) || item.id.equals(openMenu) && popupOpen();
    if (!popupOpen()) openMenu = null;
    float t = ui.hot(item.id, hover), on = ui.lit(item.id, pick || item.id.equals(marked));
    Runnable edit = act(item, true, x, y, w, art), play = act(item, false, x, y, w, art);
    ui.fill(x, y, w, h, 7, Look.mix(Look.TILE, Look.TILE_HOT, t));
    // the position of the pointer on the picture is a moment of the clip
    float along = Math.max(0, Math.min(1, (ui.mx - x) / w));
    boolean scrub = usable && t > 0.5F && ui.over(Ui.key(item.id, "art"));
    int tick = scrub ? item.startTick + Math.round(along * (item.endTick - item.startTick - 1)) : item.thumbnailTick;
    // show the clip's own picture until that moment is read
    if (!Sources.ready(item.id, tick)) tick = item.thumbnailTick;
    Sources.picture(ui, item.id, tick, x + 1, y + 1, w - 2, art - 1, 6, usable ? -1 : 0x59FFFFFF);
    clickable(item, Ui.key(item.id, "body"), x, y, w, h, edit);
    Zone zone = clickable(item, Ui.key(item.id, "art"), x, y, w, art, play);
    if (!usable) zone.tip(Words.error(new ReplayError(QuickExport.reason(item), "", 0)));
    if (scrub) scrubber(item, x, y + art, w, along, t);
    if (!usable || item.health == LibraryItem.Health.DAMAGED) badge(Words.unusable(item), "triangle-alert", x + 6 + 18 * tickShown(item, t, pick), y + 5.5F, Look.WARN);
    // over the picture. the actions show on hover, the length always
    String length = usable ? Words.length(item.endTick - item.startTick) : "";
    if (!length.isEmpty()) {
      float lw = ui.width(length, 9) + 8;
      ui.fill(x + w - lw - 5, y + art - 18, lw, 13, 4, Look.alpha(0xC808090C, 1));
      ui.centered(length, x + w - lw / 2 - 5, y + art - 11.5F, 9, Look.TEXT);
    }
    chips(item, x + 6, y + art - 18, w - 60);
    if (usable && t > 0.02F) {
      float keep = ui.fade;
      ui.fade *= t;
      float r = 13 + ui.hot(Ui.key(item.id, "art")) * 1, cx = x + w / 2, cy = y + art / 2;
      ui.fill(cx - r, cy - r, 2 * r, 2 * r, r, 0xB808090C);
      ui.icon("play", cx - 6, cy - 7, 14, -1);
      ui.fade = keep;
    }
    corner(item, x, y, w, t, pick);
    ui.outline(x, y, w, h, 7, Look.mix(Look.mix(Look.TILE_EDGE, Look.TILE_EDGE_HOT, t), Look.ACCENT, on));
    info(item, x + 8, y + art, w - 16, INFO, t, usable, edit, usable ? w - 16 : 0);
  }

  private boolean hovering(LibraryItem item) {
    for (String part : PARTS) if (ui.over(Ui.key(item.id, part))) return true;
    return false;
  }

  private static final String[] PARTS = {"body", "art", "star", "pick", "more", "edit", "export"};

  private Zone clickable(LibraryItem item, Object id, float x, float y, float w, float h, Runnable main) {
    return ui.zone(id, x, y, w, h).click(() -> {
      if (ui.ctrl || ui.shift || !picked.isEmpty()) pick(item, ui.shift);
      else if (item.playable()) {
        Gfx.click();
        main.run();
      } else marked = item.id;
    }).right(() -> menu(item, ui.mx, ui.my));
  }

  /**
   * Draw the name and details.
   *
   * <p>Edit and Export slide in at the right on hover.
   */
  private void info(LibraryItem item, float x, float y, float w, float h, float t, boolean usable, Runnable edit, float room) {
    float tools = usable ? t : 0, wide = 0;
    float ew = ui.buttonWidth("Edit", null) - 4, xw = 24;
    if (tools > 0.02F) wide = (ew + xw + 8) * tools;
    if (item.id.equals(renaming)) {
      ui.field(rename, x - 2, y + 4, w + 4, 19, null);
      ui.text(ui.trim(detail(item), w, 9), x, y + 29, 9, Look.DIM);
      return;
    }
    String title = Sources.shown(item);
    ui.text(ui.trim("§l" + title, w - wide), x, y + 12, 10, usable ? 0xFFEEF2FA : 0xFF7E8695);
    ui.text(ui.trim(detail(item), w - wide, 9), x, y + 25, 9, usable ? 0xFF98A2B3 : Look.DIM);
    if (tools <= 0.02F) return;
    float keep = ui.fade, right = x + w + 3;
    ui.fade *= tools;
    right -= xw;
    ui.iconButton(Ui.key(item.id, "export"), "upload", right, y + 7, xw - 1, false, !export.running(), Look.SOFT, () -> quick(item))
        .tip("Export for Discord: under 20 MB");
    right -= ew + 3;
    ui.button(Ui.key(item.id, "edit"), "Edit", null, right, y + 8, ew, 20, Ui.RAISED, true, edit);
    ui.fade = keep;
  }

  private static String detail(LibraryItem item) {
    boolean named = !item.name.isEmpty();
    String when = Words.clock(item.createdMillis);
    if (!Prefs.data.sort.equals("NEW")) when = Words.ago(item.createdMillis);
    String size = Words.bytes(item.bytes);
    return named ? Words.server(item.server) + ", " + when + "  \u00B7  " + size
        : T.t(item.kind == Kind.RECORDING ? "Whole match" : "Clip") + (Prefs.data.sort.equals("NEW") ? "" : ", " + when) + "  \u00B7  " + size;
  }

  /**
   * Draw the star, tick box and menu on the top corners of the picture.
   */
  private void corner(LibraryItem item, float x, float y, float w, float t, boolean pick) {
    Object star = Ui.key(item.id, "star"), more = Ui.key(item.id, "more");
    float keep = ui.fade, seen = Math.max(t, ui.lit(star, item.favourite)), right = x + w - 5;
    if (t > 0.02F) {
      ui.fade = keep * t;
      round(more, "ellipsis", right - 17, y + 5, 0xFFE4E8F0);
      ui.zone(more, right - 18, y + 4, 19, 19).click(() -> {
        Gfx.click();
        menu(item, right - 17, y + 24);
      }).tip("More");
    }
    if (seen > 0.02F) {
      ui.fade = keep * seen;
      float at = right - 17 - 20 * t;
      float pop = ui.ease(star, 4, item.favourite ? 1 : 0, 0.3F);
      round(star, item.favourite ? "star-filled" : "star", at, y + 5, Look.mix(0xFFE4E8F0, 0xFFFFD166, pop));
      ui.zone(star, at - 1, y + 4, 19, 19).click(() -> {
        Gfx.click();
        library.favourite(item.id, !item.favourite);
        if (tab == 3) stale();
      }).tip(item.favourite ? "Remove from favorites" : "Add to favorites");
    }
    ui.fade = keep * tickShown(item, t, pick);
    tick(item, x + 6, y + 6, pick);
    ui.fade = keep;
  }

  /**
   * Returns how visible the tick box is, from 0 to 1.
   *
   * <p>It shows on hover and while something is picked.
   */
  private float tickShown(LibraryItem item, float t, boolean pick) {
    return Math.max(Math.max(t, ui.ease("ticks", 4, picked.isEmpty() ? 0 : 1, Look.SWITCH)), ui.lit(Ui.key(item.id, "pick"), pick));
  }

  private void tick(LibraryItem item, float x, float y, boolean pick) {
    if (ui.fade >= 0.02F) box(ui, Ui.key(item.id, "pick"), x, y, pick, () -> pick(item, ui.shift));
  }

  static void box(Ui ui, Object box, float x, float y, boolean pick, Runnable flip) {
    float on = ui.lit(box, pick), t = ui.hot(box);
    ui.fill(x, y, 15, 15, 4, Look.mix(0xB808090C, Look.ACCENT, on));
    ui.outline(x, y, 15, 15, 4, Look.mix(Look.mix(0x70FFFFFF, 0xC0FFFFFF, t), Look.ACCENT_SOFT, on));
    if (on > 0.02F) ui.icon("check", x + 2.5F, y + 2.5F, 10, Look.alpha(Look.INK, on));
    ui.zone(box, x - 2, y - 2, 19, 19).click(flip).tip("Select, Ctrl+click also works");
  }

  private void round(Object id, String icon, float x, float y, int color) {
    float t = ui.hot(id);
    ui.fill(x, y, 17, 17, 5, Look.mix(0xB808090C, 0xE6262B34, t));
    ui.icon(icon, x + 3, y + 3, 11, Look.mix(color, -1, t * 0.5F));
  }

  private void badge(String text, String icon, float x, float y, int color) {
    float w = ui.width(text, 9) + 21;
    ui.fill(x, y, w, 15, 4, 0xD808090C);
    ui.icon(icon, x + 4, y + 3, 9, color);
    ui.text(text, x + 16, y + 7.5F, 9, color);
  }

  /**
   * Draw small marks for what happened in the clip.
   */
  private float chips(LibraryItem item, float x, float y, float room) {
    float at = x;
    for (HighlightKind kind : HighlightKind.values()) {
      Integer count = item.highlights.get(kind);
      if (count == null || count == 0) continue;
      String text = count > 1 ? String.valueOf(count) : "";
      float w = text.isEmpty() ? 13 : 17 + ui.width(text, 9);
      if (at + w > x + room) break;
      ui.fill(at, y, w, 13, 4, 0xC808090C);
      ui.gem(at + 6.5F, y + 6.5F, 3.4F, 0, Words.color(kind));
      if (!text.isEmpty()) ui.text(text, at + 13, y + 6.5F, 9, Look.TEXT);
      at += w + 3;
    }
    return at - x;
  }

  /**
   * Draw a thin line along the lower edge of the picture, with the moment under the pointer and the highlights.
   */
  private void scrubber(LibraryItem item, float x, float bottom, float w, float along, float t) {
    float keep = ui.fade;
    ui.fade *= t;
    ui.rect(x + 1, bottom - 2, w - 2, 2, 0x50FFFFFF);
    ui.rect(x + 1, bottom - 2, (w - 2) * along, 2, Look.ACCENT);
    SourceDetails details = Sources.details(item.id);
    if (details != null)
      for (Highlight mark : details.highlights) {
        float at = (mark.tick - item.startTick) / (float) (item.endTick - item.startTick);
        if (at >= 0 && at <= 1) ui.rect(x + 1 + (w - 4) * at, bottom - 4, 2, 4, Words.color(mark.kind));
      }
    ui.fade = keep;
  }

  private void row(LibraryItem item, float x, float y, float w, float h) {
    boolean usable = item.playable(), pick = picked.contains(item.id), hover = hovering(item) || item.id.equals(openMenu) && popupOpen();
    if (!popupOpen()) openMenu = null;
    float t = ui.hot(item.id, hover), on = ui.lit(item.id, pick || item.id.equals(marked));
    float art = 62, tall = h - 8, px = x + 28;
    Runnable edit = act(item, true, px, y + 4, art, tall), play = act(item, false, px, y + 4, art, tall);
    ui.fill(x, y, w, h, 7, Look.mix(Look.mix(0x00191D24, 0xFF1B2028, t), 0xFF17233A, on));
    clickable(item, Ui.key(item.id, "body"), x, y, w, h, edit);
    float keep = ui.fade;
    tick(item, x + 7, y + h / 2 - 7.5F, pick);
    Sources.picture(ui, item.id, item.thumbnailTick, px, y + 4, art, tall, 4, usable ? -1 : 0x59FFFFFF);
    clickable(item, Ui.key(item.id, "art"), px, y + 4, art, tall, play);
    if (usable && t > 0.02F) {
      ui.fade = keep * t;
      ui.fill(px + art / 2 - 9, y + h / 2 - 9, 18, 18, 9, 0xB808090C);
      ui.icon("play", px + art / 2 - 4.5F, y + h / 2 - 5, 10, -1);
      ui.fade = keep;
    }
    float left = px + art + 10, right = x + w - 8, middle = y + h / 2;
    Object star = Ui.key(item.id, "star"), more = Ui.key(item.id, "more");
    ui.fade = keep * Math.max(0.25F, t);
    ui.iconButton(more, "ellipsis", right - 20, middle - 10, 20, false, true, () -> menu(item, right - 20, middle + 12)).tip("More");
    ui.fade = keep * (item.favourite ? 1 : Math.max(0.25F, t));
    ui.iconButton(star, item.favourite ? "star-filled" : "star", right - 43, middle - 10, 20, false, true, item.favourite ? 0xFFFFD166 : Look.MUTED, () -> {
      library.favourite(item.id, !item.favourite);
      if (tab == 3) stale();
    }).tip(item.favourite ? "Remove from favorites" : "Add to favorites");
    ui.fade = keep;
    float ew = ui.buttonWidth("Edit", null, 40), tools = right - 48, numbers = tools - 78 - ew;
    if (usable && t > 0.02F) {
      ui.fade = keep * t;
      ui.iconButton(Ui.key(item.id, "export"), "upload", tools - 22, middle - 11, 22, false, !export.running(), Look.SOFT, () -> quick(item))
          .tip("Export for Discord: under 20 MB");
      ui.button(Ui.key(item.id, "edit"), "Edit", null, tools - 26 - ew, middle - 10, ew, 20, Ui.RAISED, true, edit);
    }
    ui.fade = keep * (usable ? 1 - t : 1);
    ui.right(Words.bytes(item.bytes), tools - 4, middle, 9.5F, Look.DIM);
    if (usable) ui.right(Words.length(item.endTick - item.startTick), tools - 62, middle, 9.5F, Look.MUTED);
    ui.fade = keep;
    if (item.id.equals(renaming)) {
      ui.field(rename, left - 6, middle - 11, Math.min(260, numbers - left), 22, null);
      return;
    }
    float marks = 0;
    if (w > 700) marks = 96;
    if (!usable || item.health == LibraryItem.Health.DAMAGED) badge(Words.unusable(item), "triangle-alert", numbers - 122, middle - 7.5F, Look.WARN);
    else if (marks > 0) chips(item, numbers - marks, middle - 6.5F, marks);
    float room = numbers - left - Math.max(marks, usable && item.health != LibraryItem.Health.DAMAGED ? 0 : 126) - 8;
    ui.text(ui.trim("§l" + Sources.shown(item), room), left, middle - 6, 10, usable ? 0xFFEEF2FA : 0xFF7E8695);
    String detail = (item.name.isEmpty() ? T.t(item.kind == Kind.RECORDING ? "Whole match" : "Clip") : Words.server(item.server))
        + ", " + (Prefs.data.sort.equals("NEW") ? Words.clock(item.createdMillis) : Words.ago(item.createdMillis));
    ui.text(ui.trim(detail, room, 9), left, middle + 7, 9, usable ? 0xFF98A2B3 : Look.DIM);
  }

  private void empty(float x, float y, float w, float h) {
    float cx = x + w / 2, cy = y + h / 2 - 16;
    ClipsModule module = Features.get(ClipsModule.class);
    String title, text = "", button = null, icon = "film";
    Runnable action = null;
    boolean none = library.items().isEmpty() && tab != EDITS, off = module != null && !module.enabled();
    if (none && reading) {
      title = "Reading your clips";
    } else if (none) {
      String clip = module == null ? "F9" : UiPart.keyName(module.clipKey.code()), record = module == null ? "F8" : UiPart.keyName(module.recordKey.code());
      title = "No clips yet";
      int seconds = module == null ? 30 : Math.round(module.length.get());
      text = off ? "Turn Clips on, and one key saves the last seconds of a fight."
          : clip.isEmpty() ? record.isEmpty() ? "Set a clip key on the Clips card." : T.f("Set a clip key on the Clips card, or press %s to record a whole match.", record)
          : record.isEmpty() ? T.f("Press %s in a fight to save its last %d seconds.", clip, seconds)
          : T.f("Press %s in a fight to save its last %d seconds, or %s to record a whole match.", clip, seconds, record);
      if (off && !module.serverBlocked()) {
        button = "Turn on Clips";
        action = () -> {
          module.enabled(true);
          dev.sui.Sui.config().save(dev.sui.Sui.hud());
          say("Clips are on");
        };
      }
      icon = "video";
    } else if (tab == EDITS && search.text().trim().isEmpty()) {
      title = "No edits yet";
      text = "What you cut, title or color in the editor is kept here.";
      icon = "scissors";
    } else if (tab == 3 && filter < 0 && server == null && search.text().trim().isEmpty()) {
      title = "No favorites yet";
      text = "Star a clip or recording to keep it here.";
      icon = "star";
    } else {
      title = "Nothing matches";
      text = "";
      button = "Show everything";
      icon = "search";
      action = () -> {
        filter = -1;
        server = null;
        search.text("");
        stale();
        if (tab == 3) tab(0);
      };
    }
    float in = ui.ease(title, 4, 1, 0.25F, 0), keep = ui.fade;
    ui.fade *= in;
    ui.fill(cx - 21, cy - 46, 42, 42, 12, 0xFF191D24);
    ui.outline(cx - 21, cy - 46, 42, 42, 12, 0xFF262C37);
    ui.icon(icon, cx - 10, cy - 35, 20, 0xFF7C8799);
    ui.centered("§l" + title, cx, cy + 10, 12, Look.TEXT);
    List<String> lines = text.isEmpty() ? Collections.<String>emptyList() : ui.wrap(text, 300, 10);
    for (int i = 0; i < lines.size(); i++) ui.centered(lines.get(i), cx, cy + 27 + i * 13.5F, 10, Look.MUTED);
    if (button != null) {
      float bw = ui.buttonWidth(button, null) + 8;
      ui.button("empty", button, null, cx - bw / 2, cy + 30 + lines.size() * 13.5F, bw, 22, off && none ? Ui.PRIMARY : Ui.RAISED, true, action);
    }
    if (none && reading) ui.progress("reading", cx - 50, cy + 27, 100, 3, -1);
    ui.fade = keep;
  }

  private void pickBar(float x, float bottom, float w, float shown) {
    float h = 32, y = ui.snap(bottom - h * shown), keep = ui.fade;
    ui.fade *= shown;
    ui.live = picks() > 0 && closingAt == 0;
    ui.zone("pick bar", x, y, w, h);
    ui.fill(x, y, w, h, 8, 0xFF17233A);
    ui.outline(x, y, w, h, 8, 0xFF2B477A);
    int count = Math.max(1, picks());
    ui.text("§l" + T.f("%d selected", count), x + 12, y + h / 2, 10, 0xFFD6E5FF);
    float right = x + w - 6;
    ui.iconButton("unpick", "x", right - 20, y + 6, 20, false, true, this::unpick).tip("Clear the selection", "Esc");
    right -= 26;
    if (tab == EDITS) {
      float bw = ui.buttonWidth("Delete", "trash-2");
      ui.button("delete edits", "Delete", "trash-2", right - bw, y + 6, bw, 20, Ui.DANGEROUS, true, () -> edits.delete(edits.chosen()));
      right -= bw + 5;
      bw = ui.buttonWidth("Render", "film");
      ui.button("render edits", "Render", "film", right - bw, y + 6, bw, 20, Ui.PRIMARY, true, () -> render(edits.chosen()));
      ui.live = closingAt == 0;
      ui.fade = keep;
      return;
    }
    String[] labels = {"Delete", "Favorite", "Render", "Add to timeline"}, icons = {"trash-2", "star", "film", "plus"};
    boolean all = !picked.isEmpty(), playable = false;
    for (SourceId id : picked) {
      LibraryItem item = library.find(id);
      all &= item != null && item.favourite;
      playable |= item != null && item.playable();
    }
    boolean starred = all;
    for (int i = 0; i < 4; i++) {
      String label = i == 1 && starred ? "Unfavorite" : labels[i];
      float bw = ui.buttonWidth(label, icons[i]);
      right -= bw;
      float left = right;
      Runnable action = i == 0 ? () -> delete(new ArrayList<>(picked)) : i == 1 ? () -> {
        for (SourceId id : picked) library.favourite(id, !starred);
        stale();
      } : i == 2 ? () -> {
        Batch batch = new Batch(this);
        for (LibraryItem item : chosen()) batch.add(item);
        render(batch);
      } : () -> timelineMenu(left, y);
      ui.button(labels[i], label, icons[i], right, y + 6, bw, 20, i == 3 ? Ui.PRIMARY : i == 0 ? Ui.DANGEROUS : Ui.RAISED, i < 2 || playable, action);
      right -= 5;
    }
    ui.live = closingAt == 0;
    ui.fade = keep;
  }

  private void unpick() {
    picked.clear();
    edits.picked.clear();
  }

  private void pick(LibraryItem item, boolean range) {
    SourceId last = null;
    for (SourceId id : picked) last = id;
    if (range && last != null) {
      int a = -1, b = -1;
      for (int i = 0; i < matching.size(); i++) {
        if (matching.get(i).id.equals(last)) a = i;
        if (matching.get(i).id.equals(item.id)) b = i;
      }
      if (a >= 0 && b >= 0) {
        for (int i = Math.min(a, b); i <= Math.max(a, b); i++) picked.add(matching.get(i).id);
        return;
      }
    }
    if (!picked.remove(item.id)) picked.add(item.id);
  }

  /**
   * Returns the picked items from oldest to newest, which is the order they happened in.
   */
  private List<LibraryItem> chosen() {
    List<LibraryItem> out = new ArrayList<>();
    for (SourceId id : picked) {
      LibraryItem item = library.find(id);
      if (item != null && item.playable()) out.add(item);
    }
    out.sort(Comparator.comparingLong(i -> i.createdMillis));
    return out;
  }

  private void timelineMenu(float x, float y) {
    List<LibraryItem> items = chosen();
    Menu menu = new Menu(this).least(150);
    menu.item("New project", "plus", null, true, () -> toProject(null, items));
    List<ProjectInfo> projects = Replays.engine().projects().list();
    if (!projects.isEmpty()) menu.line();
    for (int i = 0; i < Math.min(8, projects.size()); i++) {
      String name = projects.get(i).name;
      menu.item(EditorScreen.named(name), "film", null, true, () -> toProject(name, items));
    }
    open(menu.under(x, y + 4, y + 26));
  }

  private void toProject(String project, List<LibraryItem> items) {
    if (export.running()) {
      warn("Wait for the export, or cancel it");
      return;
    }
    Away.leaveTo(this, "edit", () -> {
      picked.clear();
      go(EditorScreen.with(this, project, items));
    });
  }

  private void menu(LibraryItem item, float x, float y) {
    if (!picked.isEmpty() && !picked.contains(item.id)) picked.clear();
    openMenu = item.id;
    boolean usable = item.playable();
    Runnable edit = act(item, true, ui.w / 2 - 80, ui.h / 2 - 45, 160, 90), play = act(item, false, ui.w / 2 - 80, ui.h / 2 - 45, 160, 90);
    Menu menu = new Menu(this).least(170);
    menu.item("Play", "play", "Space", usable, play);
    menu.item("Edit", "scissors", "Enter", usable, edit);
    menu.item("Export for Discord", "upload", null, usable && !export.running(), () -> quick(item));
    menu.line();
    if (item.health == LibraryItem.Health.DAMAGED) menu.item("Repair", "refresh-cw", null, true, () -> repair(item));
    menu.item("Rename", "pencil", "F2", true, () -> beginRename(item));
    menu.item(item.favourite ? "Remove from favorites" : "Add to favorites", item.favourite ? "star-filled" : "star", null, true,
        () -> {
          library.favourite(item.id, !item.favourite);
          stale();
        });
    menu.item(picked.contains(item.id) ? "Unselect" : "Select", "check", null, true, () -> pick(item, false));
    menu.item("Show in folder", "folder", null, true, () -> Desktop.show(library.file(item.id)));
    menu.line();
    menu.danger("Delete", "trash-2", "Del", () -> delete(Collections.singletonList(item.id)));
    open(menu.at(x, y));
  }

  private void repair(LibraryItem item) {
    say(T.f("Repairing %s", ui.trim(Sources.title(item), 160)), "refresh-cw", Look.ACCENT_SOFT, null, null);
    library.repair(item.id).onEnd(job -> {
      Sources.forget(item.id);
      stale();
      if (job.error() != null) warn(T.f("Not repaired: %s", Words.error(job.error())));
      else say("Repaired, the old file is kept as .bak");
    });
  }

  private void beginRename(LibraryItem item) {
    renaming = item.id;
    rename.placeholder("Name");
    rename.text(item.name.isEmpty() ? Sources.title(item) : item.name);
    ui.focus(rename);
    rename.selectAll();
  }

  private void endRename(String text) {
    LibraryItem item = renaming == null ? null : library.find(renaming);
    renaming = null;
    if (item == null) return;
    String name = text.trim(), automatic = Words.title(item.withName(""), Sources.hits(item));
    if (name.equals(automatic)) name = "";
    if (name.equals(item.name)) return;
    ReplayError error = library.rename(item.id, name);
    if (error != null) warn(T.f("Not renamed: %s", Words.error(error)));
    stale();
  }

  private void quick(LibraryItem item) {
    Away.leaveTo(this, "export", () -> export.start(item));
  }

  private void delete(List<SourceId> ids) {
    if (ids.isEmpty()) return;
    LibraryItem first = library.find(ids.get(0));
    String title = ids.size() == 1 && first != null ? T.f("Delete \"%s\"?", ui.trim(Sources.title(first), 150)) : T.n(ids.size(), "Delete %d item? / Delete %d items?");
    TreeSet<String> projects = new TreeSet<>();
    for (SourceId id : ids) projects.addAll(library.usedBy(id));
    StringBuilder body = new StringBuilder(T.t(ids.size() == 1 ? "It goes to the recycle bin." : "They go to the recycle bin."));
    if (!projects.isEmpty()) {
      List<String> names = new ArrayList<>(projects);
      String some = String.join(", ", names.subList(0, Math.min(3, names.size())));
      if (names.size() > 3) some = T.f("%s and %d more", some, names.size() - 3);
      body.append('\n').append(T.f(names.size() == 1 ? "Used in %s: it will be missing there." : "Used in %s: missing there afterwards.", some));
    }
    ask(new Dialog(this, title, body.toString()).answer("Cancel", Ui.RAISED, null).answer("Delete", Ui.DANGEROUS, () ->
        remove(ids, false)));
  }

  private void remove(List<SourceId> ids, boolean forGood) {
    library.delete(ids, forGood).onEnd(job -> {
      picked.removeAll(ids);
      stale();
      List<SourceId> left = new ArrayList<>();
      for (SourceId id : ids) if (library.find(id) != null) left.add(id);
      if (job.error() == null) say(ids.size() == 1 ? "Deleted" : T.n(ids.size(), "%d item deleted / %d items deleted"));
      else if (job.error().code == ReplayError.Code.NO_BIN && !left.isEmpty())
        ask(new Dialog(this, left.size() == 1 ? "Delete it for good?" : T.n(left.size(), "Delete %d item for good? / Delete %d items for good?"),
            left.size() == 1 ? "The recycle bin cannot take this file. You will not get it back." : "The recycle bin cannot take these files. You will not get them back.")
            .answer("Keep", Ui.RAISED, null).answer("Delete for good", Ui.DANGEROUS, () -> remove(left, true)));
      else warn(T.f("Not deleted: %s", Words.error(job.error())));
    });
  }

  @Override
  protected void key(char typed, int key, boolean repeat) {
    if (render != null) {
      if (key == Keyboard.KEY_ESCAPE && !repeat) render.back();
      return;
    }
    if (key == Keyboard.KEY_ESCAPE) {
      if (picks() > 0) unpick();
      else if (!search.text().isEmpty()) {
        search.text("");
        stale();
      } else leave();
      return;
    }
    if (ui.ctrl && key == Keyboard.KEY_F) ui.focus(search);
    else if (tab == EDITS && edits.key(key)) return;
    else if (ui.ctrl && key == Keyboard.KEY_A) for (LibraryItem item : matching) picked.add(item.id);
    else if (key == Keyboard.KEY_DELETE) {
      if (!picked.isEmpty()) delete(new ArrayList<>(picked));
      else if (marked != null && library.find(marked) != null) delete(Collections.singletonList(marked));
    } else if (key == Keyboard.KEY_LEFT || key == Keyboard.KEY_RIGHT || key == Keyboard.KEY_UP || key == Keyboard.KEY_DOWN) mark(key);
    else if (marked != null && library.find(marked) != null) {
      LibraryItem item = library.find(marked);
      if (key == Keyboard.KEY_F2) beginRename(item);
      else if (item.playable() && (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_SPACE)) {
        float[] p = place(item.id);
        if (p != null) act(item, key == Keyboard.KEY_RETURN, p[0], p[1], p[2], p[3]).run();
      }
    } else if (typed > ' ' && !ui.ctrl && !ui.alt && Character.isLetterOrDigit(typed)) {
      // typing starts a search
      ui.focus(search);
      search.key(typed, key, false, false);
    }
  }

  private float[] place(SourceId id) {
    for (int i = 0; i < shown.size(); i++)
      if (shown.get(i) instanceof LibraryItem && ((LibraryItem) shown.get(i)).id.equals(id)) {
        float[] p = places.get(i);
        float y = MARGIN + HEADER + 43 + p[1] - scroll.at;
        return Prefs.data.list ? new float[] {2 * MARGIN + 28, y + 4, 62, ROW - 8} : new float[] {2 * MARGIN + p[0], y, p[2], p[3] - INFO};
      }
    return null;
  }

  private void mark(int key) {
    if (matching.isEmpty()) return;
    int at = -1;
    for (int i = 0; i < matching.size(); i++) if (matching.get(i).id.equals(marked)) at = i;
    if (at < 0) at = 0;
    else if (key == Keyboard.KEY_LEFT) at--;
    else if (key == Keyboard.KEY_RIGHT) at++;
    else at = beside(at, key == Keyboard.KEY_DOWN ? 1 : -1);
    at = Math.max(0, Math.min(matching.size() - 1, at));
    marked = matching.get(at).id;
    int index = shown.indexOf(matching.get(at));
    if (index >= 0) {
      float[] p = places.get(index);
      scroll.show(Math.max(0, p[1] - HEADING), p[1] + p[3] + 6, ui.h - 2 * MARGIN - HEADER - 43 - MARGIN);
    }
  }

  /**
   * Returns the nearest item in the next row up or down.
   *
   * <p>Days start new rows, so this is looked up by position.
   */
  private int beside(int at, int step) {
    float[] here = places.get(shown.indexOf(matching.get(at)));
    int best = at;
    float bestGap = Float.MAX_VALUE;
    for (int i = at + step; i >= 0 && i < matching.size(); i += step) {
      float[] p = places.get(shown.indexOf(matching.get(i)));
      if (p[1] == here[1]) continue;
      if (best != at && p[1] != places.get(shown.indexOf(matching.get(best)))[1]) break;
      float gap = Math.abs(p[0] - here[0]);
      if (gap < bestGap) {
        bestGap = gap;
        best = i;
      }
    }
    return best;
  }

  private void go(GuiScreen screen) {
    mc.displayGuiScreen(screen);
  }

  /**
   * Open a saved edit, which grows out of its picture.
   */
  void edit(String project, LibraryItem cover, float x, float y, float w, float h) {
    if (working()) {
      warn("Wait for the export, or cancel it");
      return;
    }
    float[] at = {x / ui.w, y / ui.h, w / ui.w, h / ui.h};
    Away.leaveTo(this, "edit", () -> go(EditorScreen.saved(this, project, cover, at)));
  }

  void edit(LibraryItem item) {
    act(item, true, ui.w / 2 - 80, ui.h / 2 - 45, 160, 90).run();
  }

  void askToStop(Runnable then) {
    export.askToStop(then);
  }

  private void leave() {
    if (closingAt != 0) return;
    if (export.running()) {
      askToStop(this::leave);
      return;
    }
    if (making()) {
      render.back();
      return;
    }
    // a pause menu of a world that was left leads nowhere
    next = Away.inWorld() ? from : from instanceof GuiMainMenu || from instanceof dev.sui.gui.ModuleMenu ? from : null;
    // it melts into the menu and the pause menu. there is nothing to melt into in the game, so it fades out first
    if (next != null && Replays.engine().player().session() == null) go(next);
    else closingAt = ui.now;
  }

  @Override
  protected boolean animating() {
    return working() || reading;
  }

  @Override
  public boolean working() {
    return export.running() || making();
  }

  @Override
  protected float toastBottom() {
    return ui.h - MARGIN - 12;
  }

  /**
   * Create a project that only contains this item.
   */
  static Project alone(LibraryItem item) {
    return Edits.addClip(new Project(fileName(Sources.title(item)), null, null, null, 1, null), -1, item);
  }

  /**
   * Returns the name without characters Windows does not allow.
   */
  static String fileName(String name) {
    String clean = name.replace(':', '.').replaceAll("[<>\"/\\\\|?*\\p{Cntrl}]", "").trim().replaceAll("[. ]+$", "");
    return clean.isEmpty() ? "Untitled" : clean;
  }
}
