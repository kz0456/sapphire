package dev.replay.ui;

import dev.sui.gui.Emblem;
import dev.sui.gui.ScreenFade;
import dev.sapphire.text.T;
import dev.replay.api.Edits;
import dev.replay.api.EngineListener;
import dev.replay.api.ExportJob;
import dev.replay.api.ExportProgress;
import dev.replay.api.FfmpegSetup;
import dev.replay.api.Job;
import dev.replay.api.LibraryItem;
import dev.replay.api.LoadedProject;
import dev.replay.api.PlayerSession;
import dev.replay.api.Project;
import dev.replay.api.ProjectInfo;
import dev.replay.api.Projects;
import dev.replay.api.ReplayError;
import dev.replay.api.Replays;
import dev.replay.api.SourceDetails;
import dev.replay.api.SourceId;
import dev.replay.api.Span;
import dev.replay.ui.kit.ClipsScreen;
import dev.replay.ui.kit.Dialog;
import dev.replay.ui.kit.Look;
import dev.replay.ui.kit.Menu;
import dev.replay.ui.kit.TextBox;
import dev.replay.ui.kit.Ui;
import dev.sui.gui.MenuPanorama;
import java.util.Collections;
import java.util.List;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Keyboard;

/**
 * The editor, with the preview over a timeline and the library, inspector and export at its sides when wanted.
 */
final class EditorScreen extends ClipsScreen implements EngineListener {
  private static final float TOP = 36, BAR = 34, MIN_LINE = 104;
  private static final double[] RATES = {0.25, 0.5, 1, 2, 4, 8};

  private final GuiScreen from;
  private final Projects projects = Replays.engine().projects();

  /**
   * How the editor was opened.
   */
  private String wanted, wished;
  private List<LibraryItem> bring = Collections.emptyList();
  private LibraryItem first, cover;
  private float[] origin;

  private Desk desk;
  private Timeline line;
  private Viewport view;
  private Inspector inspector;
  private Shelf shelf;
  private ExportPanel panel;
  private final Exporting exporting = new Exporting(this);

  private Job<PlayerSession> opening;

  /**
   * Whether the library is being read again, and whether it already was.
   *
   * <p>A second failure is shown.
   */
  private boolean looking, looked;
  private ReplayError error;
  private String errorTitle = "";
  private boolean begun, fresh, leaving, held, inspecting, shelved, exportOpen;

  /**
   * Whether it closes as soon as a frame has said that the player's own resource packs are loaded, and whether one has.
   */
  private boolean parting, told;
  private long openedAt, readyAt, askedAt, closingAt, seekAt;
  private double startTick;
  private double playRate = 1;
  private Project looped;

  private EditorScreen(GuiScreen from) {
    this.from = from;
  }

  /**
   * Create an editor with the project that was open last, or a new one.
   */
  static EditorScreen last(GuiScreen from) {
    EditorScreen screen = new EditorScreen(from);
    screen.wanted = screen.projects.last();
    screen.wished = "Untitled";
    return screen;
  }

  /**
   * Create an editor with an item on the timeline, in its own project from before or a new one.
   */
  static EditorScreen of(GuiScreen from, LibraryItem item, float[] origin) {
    EditorScreen screen = new EditorScreen(from);
    screen.first = item;
    screen.origin = origin;
    screen.wished = LibraryScreen.fileName(Sources.title(item));
    if (Replays.engine().library().usedBy(item.id).contains(screen.wished)) screen.wanted = screen.wished;
    else screen.bring = Collections.singletonList(item);
    return screen;
  }

  /**
   * Create an editor with a saved project.
   *
   * @param cover What its card in the library shows, or null.
   * @param origin Where that is, as fractions of the screen.
   */
  static EditorScreen saved(GuiScreen from, String project, LibraryItem cover, float[] origin) {
    EditorScreen screen = new EditorScreen(from);
    screen.wanted = project;
    screen.wished = "Untitled";
    screen.cover = cover;
    screen.origin = cover == null ? null : origin;
    return screen;
  }

  /**
   * Create an editor with items added to a project, where null means a new one.
   */
  static EditorScreen with(GuiScreen from, String project, List<LibraryItem> items) {
    EditorScreen screen = new EditorScreen(from);
    screen.wanted = project;
    screen.wished = "Untitled";
    screen.bring = items;
    return screen;
  }

  @Override
  public void initGui() {
    super.initGui();
    if (begun) return;
    begun = true;
    Prefs.load();
    Replays.engine().addListener(this);
    if (wanted == null) create(wished);
    else load(wanted);
  }

  private void create(String name) {
    projects.create(name).onEnd(job -> {
      if (job.result() == null) {
        stop("The project could not be made", job.error());
        return;
      }
      fresh = true;
      show(job.result(), first == null);
    });
  }

  private void load(String name) {
    projects.load(name).onEnd(job -> {
      LoadedProject loaded = job.result();
      if (loaded == null) {
        stop(T.f("\"%s\" could not be opened", name), job.error());
        return;
      }
      fresh = false;
      show(loaded.project, true);
      if (loaded.fromBackup) warn("The project was damaged. This is its last good copy");
      else if (!loaded.missing.isEmpty()) warn(T.n(loaded.missing.size(), "%d clip has no file any more / %d clips have no file any more"));
    });
  }

  private void stop(String title, ReplayError why) {
    errorTitle = title;
    error = why == null ? ReplayError.of(ReplayError.Code.INTERNAL) : why;
  }

  /**
   * Show a project.
   *
   * @param touch Whether what is brought along counts as a change.
   */
  private void show(Project project, boolean touch) {
    if (leaving) return;
    PlayerSession session = desk == null ? null : desk.session;
    error = null;
    for (dev.replay.api.Clip clip : project.clips)
      if (clip.packs != null) {
        Replays.engine().resourcePacks().refresh();
        break;
      }
    projects.last(project.name);
    // it keeps the look it is shown with from now on
    if (project.style == null) project = project.withStyle(Prefs.style());
    Project next = project;
    int before = project.duration();
    for (LibraryItem item : bring) next = Edits.addClip(next, -1, item);
    desk = new Desk(this, touch ? project : next);
    if (touch && next != project) desk.edit(next);
    else if (next != project) projects.save(next);
    if (bring.size() > 0 && before > 0) startTick = before;
    bring = Collections.emptyList();
    line = new Timeline(this, desk);
    view = new Viewport(this, desk);
    inspector = new Inspector(this, desk);
    shelf = new Shelf(this, desk, line);
    if (panel != null) panel.release();
    Desk opened = desk;
    panel = new ExportPanel(this, exporting, desk, opened::now);
    panel.close = () -> exportPanel(false);
    panel.export = this::export;
    shelved = Prefs.data.shelf && first == null || desk.now().clips.isEmpty();
    askedAt = ui.now;
    looped = null;
    if (session == null) return;
    desk.session = session;
    session.project(desk.now());
    panel.shown();
    session.seek(0);
  }

  /**
   * Open the replay itself as soon as there is something to play.
   */
  private void openSession() {
    if (desk.session != null || opening != null || looking || error != null || leaving || desk.now().clips.isEmpty()) return;
    boolean any = false;
    for (dev.replay.api.Clip clip : desk.now().clips) any |= !desk.missing(clip);
    if (!any) return;
    if (first != null) {
      // the playhead goes just before the highlight, so its place has to be known first
      SourceDetails details = Sources.details(first.id);
      if (details == null && ui.now - askedAt < 1_200_000_000L) return;
      startTick = desk.marks().isEmpty() ? 0 : Math.max(0, desk.marks().get(0).tick - 40);
      first = null;
    }
    desk.seek(startTick);
    seekAt = ui.now;
    opening = Replays.engine().player().open(desk.now(), startTick);
    opening.onEnd(job -> {
      opening = null;
      PlayerSession session = job.result();
      if (session == null) {
        if (leaving || job.error() == null) return;
        // a file was removed since the library was read. read it again, then only open the clips that are left
        if (job.error().code == ReplayError.Code.FILE_MISSING && !looked) lookAgain();
        else stop("The replay could not be loaded", job.error());
        return;
      }
      if (leaving) {
        session.close(null);
        return;
      }
      looked = false;
      desk.session = session;
      // show the title being changed in full, or a new one would be invisible at the start of its fade
      session.titlePainter((title, w, h, opacity) ->
          Titles.PAINTER.paint(title, w, h, !session.playing() && desk.titles.contains(title.id) ? 1 : opacity));
      panel.shown();
      session.muted(Prefs.data.muted);
      session.project(desk.now());
      if (Math.abs(desk.time() - session.time()) > 0.5) session.seek(desk.time());
      readyAt = ui.now;
    });
  }

  /**
   * Read the library again.
   *
   * <p>The replay opens by itself when a file is back.
   */
  private void lookAgain() {
    looking = looked = true;
    Replays.engine().library().refresh().onEnd(job -> looking = false);
  }

  @Override
  public void sessionClosed(ReplayError why) {
    if (desk != null) desk.session = null;
    if (view != null) view.grab(false);
    if (!leaving && why != null) stop("The preview stopped", why);
  }

  @Override
  public void libraryChanged() {
    Sources.changed();
  }

  private void leave() {
    if (leaving) return;
    if (exporting.busy()) {
      askToStop();
      return;
    }
    if (view != null) view.grab(false);
    if (!told && desk != null && desk.session != null && desk.session.loadsPacksOnClose()) {
      parting = true;
      return;
    }
    leaving = true;
    closingAt = ui.now;
    // it melts into the library instead of into black first
    held = ScreenFade.hold(this);
  }

  private void gone(Runnable then) {
    Replays.engine().removeListener(this);
    Replays.engine().resourcePacks().release();
    if (opening != null) opening.cancel();
    if (panel != null) panel.release();
    if (desk != null) {
      if (fresh && !desk.touched) projects.discard(desk.now().name);
      else desk.save();
    }
    PlayerSession session = desk == null ? null : desk.session;
    if (session == null) then.run();
    else session.close(then);
  }

  @Override
  public void onGuiClosed() {
    super.onGuiClosed();
    if (leaving) return;
    leaving = true;
    exporting.cancel();
    gone(() -> { });
  }

  @Override
  public void updateScreen() {
    if (told) leave();
  }

  @Override
  protected void lostFocus() {
    super.lostFocus();
    if (view != null && Viewport.grabbed()) view.grab(false);
  }

  @Override
  protected void backdrop(float partialTicks) {
    if (openedAt == 0 || ui.since(openedAt, Look.OPEN) < 1) MenuPanorama.draw(width, height, partialTicks);
  }

  @Override
  protected boolean animating() {
    if (exporting.busy() || opening != null) return true;
    return desk != null && desk.session != null && (desk.session.playing() || !desk.session.settled() || Viewport.grabbed());
  }

  @Override
  public boolean working() {
    return exporting.busy();
  }

  @Override
  protected void paint() {
    if (openedAt == 0) openedAt = ui.began;
    float open = Look.settle(ui.since(openedAt, 0.34F)), leave = closingAt == 0 ? 0 : ui.since(closingAt, Look.CLOSE);
    if (leaving && (held || leave >= 1) && closingAt != 0) {
      closingAt = 0;
      gone(() -> mc.displayGuiScreen(from));
    }
    if (leaving && closingAt == 0) leave = 1;
    ui.rect(0, 0, ui.w, ui.h, Look.alpha(Look.INK, ScreenFade.running() ? 1 : open));
    ui.live = !leaving && !parting;
    float seen = 1 - leave;
    ui.fade = seen;
    if (desk == null) {
      if (error != null) failed(ui.w / 2, ui.h / 2);
      else if (origin != null && (first != null || cover != null)) grown(new float[] {0, 0, 0, 0}, 0);
      if (!leaving) Emblem.at("editor", Emblem.Kind.PLAY, ui.w / 2 / ui.px, (ui.h - lineHeight() - BAR / 2) / ui.px, 24 / ui.px, false);
      ui.fade = seen * open;
      if (error != null) ui.iconButton("back", "chevron-left", 8, 7, 22, false, true, Look.SOFT, this::leave).tip("Back", "Esc");
      return;
    }
    openSession();
    desk.saveWhenQuiet();
    if (desk.session != null && looped != desk.now()) loop();
    view.steer(ui.dt);
    panel.compare(ui);

    boolean out = exporting.stage == Exporting.Stage.RUNNING || exporting.stage == Exporting.Stage.DONE || exporting.stage == Exporting.Stage.DOWNLOADING
        || exporting.stage == Exporting.Stage.FAILED;
    float away = ui.ease("export view", 4, out ? 1 : 0, Look.GLIDE);
    float shelfWide = ui.ease("shelf", 4, shelved && !out ? 1 : 0, Look.GLIDE) * shelfWidth();
    boolean side = (inspecting || exportOpen) && !out;
    float sideWide = ui.ease("side", 4, side ? 1 : 0, Look.GLIDE) * sideWidth();
    float lineHigh = lineHeight(), bottom = (lineHigh + BAR) * (1 - away) + 78 * away, arrive = Look.settle(ui.since(openedAt, 0.42F));
    // the export has many options, so it gets the whole height and the timeline moves over for it
    float tall = ui.ease("side", 5, side && exportOpen ? 1 : 0, Look.GLIDE), wide = ui.w - sideWide * tall;
    float middleTop = TOP, middleBottom = ui.h - bottom, middleLeft = shelfWide, middleRight = ui.w - sideWide;

    ui.fade = seen;
    ui.zone("stage", middleLeft, middleTop, middleRight - middleLeft, middleBottom - middleTop).click(desk::nothing);
    float[] at = Picture.fit(ui, panel.shape(), middleLeft + 8, middleTop + 8, middleRight - middleLeft - 16, middleBottom - middleTop - 16);
    preview(at, open, out);
    ui.live = !leaving && !parting;

    // the lower part slides in from below, and out for the export
    float slide = (1 - ui.spring(openedAt, 24, 3, 26)) * 26 + (lineHigh + BAR) * away;
    if (away < 0.99F) {
      ui.fade = seen * arrive * (1 - away);
      ui.live = !leaving && !parting && !out;
      float y = ui.snap(ui.h - lineHigh - BAR + slide);
      ui.rect(0, y, ui.w, ui.h - y, Look.PANEL);
      ui.rect(0, y, ui.w, ui.px, Look.LINE);
      transport(y, wide);
      ui.rect(0, y + BAR - ui.px, wide, ui.px, 0xFF1C2028);
      line.draw(ui, 0, y + BAR, wide, lineHigh, Look.settle(ui.since(openedAt, 0.5F)));
      splitter("line split", 0, y - 3, wide, 6, true, v -> Prefs.data.timelineHeight = Math.max(MIN_LINE, Math.min(ui.h * 0.55F, ui.h - v - BAR)));
    }
    ui.fade = seen;
    ui.live = !leaving && !parting && !out;
    if (shelfWide > 0.5F) pane(shelfWide - shelfWidth(), shelfWidth(), middleTop, ui.h - middleTop - (lineHigh + BAR), true);
    if (sideWide > 0.5F) pane(ui.w - sideWide, sideWidth(), middleTop, ui.h - middleTop - (lineHigh + BAR) * (1 - tall), false);
    ui.live = !leaving && !parting;
    if (away > 0.01F) {
      ui.fade = seen * away;
      if (out) exportView(ui.h - 78 + (1 - away) * 20);
    }
    ui.fade = seen * open;
    top(out);
    ui.fade = 1;
    shelf.ghost(ui);
    told = parting;
  }

  private float shelfWidth() {
    return Math.max(150, Math.min(ui.w * 0.32F, Prefs.data.shelfWidth));
  }

  private float sideWidth() {
    return Math.max(194, Math.min(ui.w * 0.36F, Prefs.data.sideWidth));
  }

  private float lineHeight() {
    return Math.max(MIN_LINE, Math.min(ui.h * 0.55F, Prefs.data.timelineHeight));
  }

  private interface Set {
    void to(float value);
  }

  /**
   * Add an edge between two parts that can be dragged.
   */
  private void splitter(String id, float x, float y, float w, float h, boolean flat, Set set) {
    float t = Math.max(ui.hot(id), ui.holding(id) ? 1 : 0);
    if (t > 0.01F) {
      if (flat) ui.rect(x, y + h / 2 - 0.5F, w, 1.5F, Look.alpha(Look.ACCENT, t * 0.8F));
      else ui.rect(x + w / 2 - 0.5F, y, 1.5F, h, Look.alpha(Look.ACCENT, t * 0.8F));
    }
    ui.zone(id, x, y, w, h).drag((dx, dy, done) -> {
      set.to(flat ? dy : dx);
      if (done) Prefs.save();
    });
  }

  private void pane(float x, float w, float y, float h, boolean left) {
    x = ui.snap(x);
    ui.clip(Math.max(0, x), y, Math.min(w, ui.w - Math.max(0, x)), h);
    ui.block(left ? "left pane" : "right pane", x, y, w, h);
    ui.rect(x, y, w, h, Look.PANEL);
    ui.rect(left ? x + w - ui.px : x, y, ui.px, h, Look.LINE);
    if (left) shelf.draw(ui, x, y, w, h);
    else {
      float t = ui.ease("side page", 4, exportOpen ? 1 : 0, Look.PAGE), keep = ui.fade;
      boolean alive = ui.live;
      if (t < 1) {
        ui.fade = keep * (1 - t);
        ui.live = alive && !exportOpen;
        inspector.draw(ui, x, y, w, h);
      }
      if (t > 0) {
        ui.fade = keep * t;
        ui.live = alive && exportOpen;
        panel.draw(ui, x, y, w, h);
      }
      ui.fade = keep;
      ui.live = alive;
    }
    ui.unclip();
    if (left) splitter("shelf split", x + w - 3, y, 6, h, false, v -> Prefs.data.shelfWidth = Math.max(150, Math.min(ui.w * 0.32F, v)));
    else splitter("side split", x - 3, y, 6, h, false, v -> Prefs.data.sideWidth = Math.max(194, Math.min(ui.w * 0.36F, ui.w - v)));
  }

  /**
   * Draw the library's picture on its way to the preview, or waiting there for the replay.
   */
  private void grown(float[] at, float open) {
    dev.replay.api.Clip clip = desk == null || desk.now().clips.isEmpty() ? null : desk.now().clips.get(0);
    LibraryItem item = first != null ? first : clip == null ? cover : Sources.item(clip.source);
    if (item == null) return;
    float[] now = at.clone();
    if (origin != null && !ui.sprung(openedAt)) {
      float[] start = {origin[0] * ui.w, origin[1] * ui.h, origin[2] * ui.w, origin[3] * ui.w};
      if (desk == null) now = start;
      else {
        float grow = ui.spring(openedAt, 23, 7, Math.abs(at[2] - start[2]));
        for (int i = 0; i < 4; i++) now[i] = start[i] + (at[i] - start[i]) * grow;
      }
    }
    Sources.picture(ui, item.id, item.thumbnailTick, now[0], now[1], now[2], now[3], 7 * (1 - open), -1);
  }

  private void preview(float[] at, float open, boolean out) {
    float keep = ui.fade, ready = desk.session == null ? 0 : ui.since(readyAt, Look.PAGE);
    ExportJob job = exporting.job();
    if (desk.now().clips.isEmpty()) {
      nothingYet(at);
      return;
    }
    if (open >= 1) ui.rect(at[0], at[1], at[2], at[3], 0xFF000000);
    if (error != null) {
      failed(at[0] + at[2] / 2, at[1] + at[3] / 2);
      return;
    }
    if (ready < 1) grown(at, open);
    if (desk.session != null) {
      ui.fade = keep * ready;
      boolean alive = ui.live;
      ui.live &= !out;
      if (job != null && job.preview() != null && job.preview().texture != 0) Picture.draw(ui, job.preview(), at, 0, -1);
      else view.draw(ui, at);
      ui.live = alive;
      ui.fade = keep;
    }
    if (desk.clip() != null && desk.missing(desk.clip()) && !out) {
      ui.rect(at[0], at[1], at[2], at[3], 0xFF0A0B0E);
      ui.icon("triangle-alert", at[0] + at[2] / 2 - 9, at[1] + at[3] / 2 - 26, 18, Look.WARN);
      ui.centered("The file of this clip is gone", at[0] + at[2] / 2, at[1] + at[3] / 2 + 6, 10, Look.MUTED);
      float fw = ui.buttonWidth("Find file", "search", 94), lw = ui.buttonWidth("Look again", "refresh-cw", 94);
      float left = at[0] + (at[2] - fw - lw - 6) / 2, top = at[1] + at[3] / 2 + 22;
      SourceId gone = desk.clip().source;
      ui.button("find file", "Find file", "search", left, top, fw, 22, Ui.PRIMARY, true, () -> relink(gone, left, top + 25));
      ui.button("look again", "Look again", "refresh-cw", left + fw + 6, top, lw, 22, Ui.RAISED, !looking, this::lookAgain);
      return;
    }
    boolean packs = !out && desk.session != null && desk.session.loadingPacks();
    if (packs || parting) {
      // show them at once, as the next picture comes when they are there
      float w = ui.width("Loading resource pack") + 28, y = at[1] + at[3] / 2;
      ui.fill(at[0] + (at[2] - w) / 2, y - 14, w, 28, 9, 0xD808090C);
      ui.centered("Loading resource pack", at[0] + at[2] / 2, y, 10, Look.TEXT);
      seekAt = ui.now;
      ui.set("wait", 4, 0);
      return;
    }
    boolean wait = !out && (desk.session == null || !desk.session.settled() && (ui.now - seekAt) / 1.0e9F > 0.25F);
    if (desk.session != null && desk.session.settled()) seekAt = ui.now;
    float t = ui.ease("wait", 4, wait ? 1 : 0, Look.SWITCH, 0);
    if (t < 0.01F) return;
    float w = Math.max(124, ui.width(desk.session == null ? "Loading the replay" : "Finding this moment")), x = at[0] + (at[2] - w) / 2, y = at[1] + at[3] / 2;
    double progress = desk.session == null ? opening == null ? 0 : opening.progress() : desk.session.seekProgress();
    ui.fade = keep * t * Math.min(1, open * open);
    ui.fill(x - 14, y - 19, w + 28, 38, 9, 0xD808090C);
    ui.centered(desk.session == null ? "Loading the replay" : "Finding this moment", x + w / 2, y - 5, 10, Look.TEXT);
    ui.progress("wait", x, y + 8, w, 3, progress <= 0 ? -1 : (float) progress);
    ui.fade = keep;
  }

  private void nothingYet(float[] at) {
    ui.fill(at[0], at[1], at[2], at[3], 8, 0xFF0C0E13);
    float cx = at[0] + at[2] / 2, cy = at[1] + at[3] / 2;
    ui.icon("film", cx - 10, cy - 34, 20, 0xFF5B6576);
    ui.centered("§lNothing on the timeline", cx, cy - 2, 12, Look.TEXT);
    ui.centered("Add a clip or recording from the library.", cx, cy + 14, 10, Look.MUTED);
    float bw = ui.buttonWidth("Open library", "panel-left", 104);
    if (!shelved) ui.button("open shelf", "Open library", "panel-left", cx - bw / 2, cy + 28, bw, 22, Ui.PRIMARY, true, () -> shelf(true));
  }

  private void failed(float cx, float cy) {
    ui.icon("triangle-alert", cx - 10, cy - 42, 20, Look.WARN);
    ui.centered("§l" + ui.trim(errorTitle, ui.w - 60, 12), cx, cy - 10, 12, Look.TEXT);
    ui.centered(Words.error(error), cx, cy + 7, 10, Look.MUTED);
    boolean project = desk == null;
    float bw = ui.buttonWidth(project ? "New project" : "Try again", "plus", 104);
    ui.button("again", project ? "New project" : "Try again", project ? "plus" : "refresh-cw", cx - bw / 2, cy + 24, bw, 22, Ui.RAISED, true, () -> {
      error = null;
      looked = false;
      if (project) create("Untitled");
    });
  }

  private void top(boolean out) {
    ui.rect(0, 0, ui.w, TOP, Look.HEADER);
    ui.rect(0, TOP - ui.px, ui.w, ui.px, Look.LINE);
    ui.block("top", 0, 0, ui.w, TOP);
    float cy = TOP / 2 - 0.5F;
    ui.iconButton("back", "chevron-left", 7, cy - 11, 22, false, true, Look.SOFT, this::leave).tip("Back to the library");
    String name = named(desk.now().name);
    float at = 36, room = Math.min(200, ui.w * 0.26F);
    String shown = ui.trim("§l" + name, room, 11);
    float nw = ui.width(shown, 11) + 24, t = ui.hot("project");
    ui.fill(at, cy - 11, nw, 22, 6, Look.mix(Look.CLEAR, 0x14FFFFFF, t));
    ui.text(shown, at + 7, cy, 11, Look.TEXT);
    ui.icon("chevron-down", at + nw - 14, cy - 4.5F, 9, Look.mix(Look.DIM, Look.TEXT, t));
    if (!out) ui.zone("project", at, cy - 11, nw, 22).tip("Projects").click(this::projectMenu);
    at += nw + 7;
    ReplayError unsaved = projects.saveError();
    float saved = ui.ease("saved", 4, desk.dirty() ? 0 : 1, Look.PAGE);
    if (unsaved != null) {
      ui.icon("triangle-alert", at, cy - 5, 10, Look.WARN);
      ui.text("Not saved", at + 14, cy, 9.5F, Look.WARN);
      float nw2 = Math.max(48, ui.width("Not saved", 9.5F));
      ui.zone("unsaved", at - 2, cy - 10, nw2 + 16, 20).tip(Words.error(unsaved)).click(() -> projects.save(desk.settled()));
      at += nw2 + 20;
    } else if (ui.w > 640 && (!fresh || desk.touched)) {
      // one that was only opened is not kept
      ui.text(desk.dirty() ? "Saving" : "Saved", at, cy, 9.5F, Look.mix(Look.MUTED, 0xFF5D6573, saved));
      at += Math.max(38, Math.max(ui.width("Saving", 9.5F), ui.width("Saved", 9.5F)) + 8);
    }
    if (desk.session != null && !desk.session.problems().isEmpty()) {
      List<ReplayError> all = desk.session.problems();
      ui.icon("triangle-alert", at + 3, cy - 5, 10, Look.WARN);
      ui.zone("problems", at, cy - 9, 18, 18).tip(Words.problems(all));
    }
    float right = ui.w - 8;
    if (out) return;
    float ew = ui.buttonWidth("Export", "film") + 6;
    right -= ew;
    ui.button("export", "Export", "film", right, cy - 11, ew, 22, exportOpen ? Ui.RAISED : Ui.PRIMARY, !desk.now().clips.isEmpty(), () -> exportPanel(!exportOpen)).tip("Video settings and export");
    float sw = ui.buttonWidth("Save", "check");
    right -= sw + 5;
    ui.button("save", "Save", "check", right, cy - 11, sw, 22, Ui.RAISED, !desk.now().clips.isEmpty(), this::save).tip("Keep it among your edits", "Ctrl+S");
    right -= 30;
    ui.iconButton("toggle side", "panel-right", right, cy - 11, 22, inspecting && !exportOpen, true, () -> {
      if (exportOpen) exportPanel(false);
      if (inspecting) hideInspector();
      else showInspector();
    }).tip(inspecting ? "Close the inspector" : "Open the inspector", "Tab");
    right -= 25;
    ui.iconButton("toggle shelf", "panel-left", right, cy - 11, 22, shelved, true, () -> shelf(!shelved)).tip(shelved ? "Close the library" : "Open the library");
    right -= 30;
    ui.iconButton("help", "circle-help", right, cy - 11, 22, false, true, () -> ask(new Shortcuts(this))).tip("Shortcuts", "?");
    right -= 30;
    ui.iconButton("redo", "redo-2", right, cy - 11, 22, false, desk.canRedo(), () -> desk.undo(true)).tip("Redo", "Ctrl+Y");
    right -= 24;
    ui.iconButton("undo", "undo-2", right, cy - 11, 22, false, desk.canUndo(), () -> desk.undo(false)).tip("Undo", "Ctrl+Z");
  }

  /**
   * Keep the project among the edits.
   *
   * <p>Changes are saved on their own too, so this is for a name and for knowing where it is.
   */
  private void save() {
    if (desk.now().clips.isEmpty()) return;
    if (!desk.now().name.matches("Untitled( \\d+)?")) {
      saved();
      return;
    }
    TextBox box = new TextBox(64).placeholder("Name");
    LibraryItem item = Sources.item(desk.now().clips.get(0).source);
    box.text(item == null ? desk.now().name : LibraryScreen.fileName(Sources.title(item)));
    ask(new Dialog(this, "Save edit", "").input(box).answer("Cancel", Ui.RAISED, null).answer("Save", Ui.PRIMARY, () -> {
      if (!box.text().trim().isEmpty() && !named(LibraryScreen.fileName(box.text()), 0)) return;
      saved();
    }));
  }

  private void saved() {
    desk.touched = true;
    fresh = false;
    desk.save();
    projects.save(desk.settled());
    if (!(from instanceof LibraryScreen)) {
      say("Saved in your edits");
      return;
    }
    say("Saved in your edits", "check", Look.GOOD, "Show", () -> {
      ((LibraryScreen) from).showEdits();
      leave();
    });
  }

  /**
   * Give the project another name.
   *
   * @param number The number behind it, as it may be taken.
   * @return Whether it has the name now.
   */
  private boolean named(String name, int number) {
    String next = number == 0 ? name : name.substring(0, Math.min(name.length(), 60)) + " " + number;
    if (next.equals(desk.now().name)) return true;
    desk.save();
    ReplayError why = projects.rename(desk.now().name, next);
    if (why != null && why.code == ReplayError.Code.NAME_TAKEN && number < 99) return named(name, number == 0 ? 2 : number + 1);
    if (why != null) {
      warn(T.f("Not renamed: %s", Words.error(why)));
      return false;
    }
    projects.last(next);
    desk.rename(next);
    return true;
  }

  private void projectMenu() {
    dev.sui.sapphire.Gfx.click();
    String now = desk.now().name;
    Menu menu = new Menu(this).least(190);
    menu.item("New project", "plus", null, true, () -> change(null));
    menu.item("Rename", "pencil", null, true, this::rename);
    menu.item("Duplicate", "copy", null, true, () -> {
      desk.save();
      projects.copy(now, now).onEnd(job -> {
        if (job.result() == null) warn(T.f("Not copied: %s", Words.error(job.error())));
        else {
          change(job.result().name);
          say("You are in the copy now");
        }
      });
    });
    menu.danger("Delete", "trash-2", null, this::delete);
    menu.line();
    for (ProjectInfo info : projects.list()) menu.pick(named(info.name), info.name.equals(now), () -> {
      if (!info.name.equals(desk.now().name)) change(info.name);
    });
    open(menu.under(36, 7, 29));
  }

  /**
   * Switch to another project, where null means a new one.
   *
   * <p>The open one is saved.
   */
  private void change(String name) {
    if (fresh && !desk.touched) {
      if (desk.now().clips.isEmpty()) projects.discard(desk.now().name);
      else projects.save(desk.now());
    }
    desk.save();
    view.fly(false);
    startTick = 0;
    first = null;
    exportPanel(false);
    if (name == null) create("Untitled");
    else load(name);
  }

  private void rename() {
    String old = desk.now().name;
    TextBox box = new TextBox(64).placeholder("Name");
    box.text(old);
    ask(new Dialog(this, "Rename project", "").input(box).answer("Cancel", Ui.RAISED, null).answer("Rename", Ui.PRIMARY, () -> {
      String next = LibraryScreen.fileName(box.text());
      if (box.text().trim().isEmpty() || next.equals(old)) return;
      desk.save();
      ReplayError why = projects.rename(old, next);
      if (why != null) {
        warn(T.f("Not renamed: %s", Words.error(why)));
        return;
      }
      projects.last(next);
      desk.rename(next);
      fresh = false;
    }));
  }

  /**
   * Returns the name of a project as it is drawn.
   *
   * <p>The player's own words stay as typed, and only the name we give is translated.
   */
  static String named(String project) {
    return project.equals("Untitled") ? T.t(project) : T.raw(project);
  }

  private void delete() {
    String name = desk.now().name;
    ask(new Dialog(this, T.f("Delete \"%s\"?", ui.trim(named(name), 150)), "Only the project goes. Your clips and recordings stay.").answer("Cancel", Ui.RAISED, null)
        .answer("Delete", Ui.DANGEROUS, () -> {
          ReplayError why = projects.delete(name);
          if (why != null) {
            warn(T.f("Not deleted: %s", Words.error(why)));
            return;
          }
          view.fly(false);
          startTick = 0;
          first = null;
          String next = null;
          for (ProjectInfo info : projects.list()) if (next == null && !info.name.equals(name)) next = info.name;
          if (next == null) create("Untitled");
          else load(next);
        }));
  }

  private void transport(float y, float wide) {
    float cy = y + BAR / 2, size = 22, top = cy - size / 2, at = 12;
    ui.block("transport", 0, y, wide, BAR);
    boolean any = !desk.now().clips.isEmpty(), session = desk.session != null, playing = desk.playing();
    at += ui.digits(Words.time(desk.time()), at, cy, 11, Look.TEXT) + 5;
    if (wide > 700) at += ui.digits("/ " + Words.time(desk.now().duration()), at, cy, 9.5F, Look.DIM);
    at = Math.max(at + 10, wide > 700 ? 128 : 70);
    at = divider(at, cy);
    ui.iconButton("split", "scissors", at, top, size, line.blade, any, () -> desk.split(desk.tick())).tip(line.blade ? "Split at the playhead. The blade is on" : "Split at the playhead", "S");
    at += 24;
    ui.iconButton("remove", "trash-2", at, top, size, false, !desk.empty(), desk::delete).tip("Delete what is selected", "Del");
    at += 24;
    ui.iconButton("title", "type", at, top, size, false, any, () -> desk.addTitle(desk.tick())).tip("Add a title", "T");
    at += 24;
    ui.iconButton("key", "diamond-plus", at, top, size, false, session, desk::addKey).tip("Add a camera key here", "I");
    at += 24;
    ui.iconButton("snap", "magnet", at, top, size, Prefs.data.snap, true, this::snap).tip(Prefs.data.snap ? "Snapping is on, Shift holds it off" : "Snapping is off", "N");

    float mid = wide / 2;
    // there is no room for the jumps, but their keys still work
    boolean marks = !desk.marks().isEmpty(), small = wide < 540;
    if (!small) ui.iconButton("mark back", "chevron-first", mid - 59, top, size, false, marks, () -> mark(-1)).tip("Previous highlight", "PgUp");
    ui.iconButton("tick back", "skip-back", mid - 36, top, size, false, any, () -> step(-1)).tip("One tick back", "Left");
    float hot = ui.hot("play");
    double unit = 1 / ui.px;
    boolean here = leaving;
    if (!leaving) {
      Emblem.playing(playing);
      here = Emblem.at("editor", Emblem.Kind.PLAY, mid * unit, cy * unit, 24 * unit, false);
      if (here) Emblem.beneath();
    }
    // it turns gray after the logo has landed as a blue one
    if (here) ui.fill(mid - 12, cy - 12, 24, 24, 8, Look.mix(0xFF252A33, Look.mix(Look.ACCENT, Look.ACCENT_SOFT, hot), ui.ease("play on", 4, any ? 1 : 0, Look.PAGE, 1)));
    float turn = ui.ease("play", 4, playing ? 1 : 0, Look.SWITCH);
    if (here && turn < 1) ui.icon("play", mid - 6, cy - 6.5F, 13, Look.alpha(Look.INK, 1 - turn));
    if (here && turn > 0) ui.icon("pause", mid - 6.5F, cy - 6.5F, 13, Look.alpha(Look.INK, turn));
    ui.zone("play", mid - 12, cy - 12, 24, 24).enabled(session).tip(playing ? "Pause" : "Play", "Space").click(this::togglePlay);
    ui.iconButton("tick on", "skip-forward", mid + 14, top, size, false, any, () -> step(1)).tip("One tick on", "Right");
    if (!small) ui.iconButton("mark on", "chevron-last", mid + 37, top, size, false, marks, () -> mark(1)).tip("Next highlight", "PgDn");
    double rate = playing ? desk.session.rate() : playRate;
    float rx = mid + (small ? 38 : 64), t = ui.hot("rate");
    ui.fill(rx, cy - 9, 34, 18, 5, Look.mix(Look.CLEAR, 0x14FFFFFF, t));
    ui.centered(T.number(Words.number(rate, 2)) + "x", rx + 17, cy, 10, rate == 1 ? Look.mix(Look.MUTED, Look.TEXT, t) : Look.ACCENT_SOFT);
    ui.zone("rate", rx, cy - 9, 34, 18).tip("Speed of the preview, J and L change it too").click(() -> {
      Menu menu = new Menu(this).least(64);
      for (double one : RATES) menu.pick(T.number(Words.number(one, 2)) + "x", playRate == one, () -> {
        playRate = one;
        if (desk.session != null) desk.session.rate(one);
      });
      open(menu.under(rx, y + 6, y + BAR - 6));
    });

    float right = wide - 10 - size;
    ui.iconButton("zoom in", "zoom-in", right, top, size, false, any, () -> line.zoom(2, -1)).tip("Zoom in", "+");
    right -= 23;
    ui.iconButton("zoom out", "zoom-out", right, top, size, false, line.zoomed(), () -> line.zoom(0.5F, -1)).tip("Zoom out. \\ shows everything", "-");
    right = divider(right - 11, cy) - 10 - 25;
    ui.iconButton("view", "eye", right, top, size, false, session, () -> open(viewMenu().underRight(wide - 60, y + 6, y + BAR - 6))).tip("What the picture shows");
    right -= 23;
    ui.iconButton("guides", "grid", right, top, size, Prefs.data.guides, session, () -> {
      Prefs.data.guides = !Prefs.data.guides;
      Prefs.save();
    }).tip("Guide lines, not in the video");
    right -= 23;
    ui.iconButton("fly", "video", right, top, size, desk.flying(), session, () -> view.fly(!desk.flying())).tip(desk.flying() ? "End the free camera" : "Free camera", "F");
    right = divider(right - 11, cy) - 10 - 25;
    ui.iconButton("mute", Prefs.data.muted ? "volume-x" : "volume-2", right, top, size, false, true, this::mute).tip(Prefs.data.muted ? "Sound on" : "Mute the preview", "M");
    right -= 23;
    if (right > mid + 104) ui.iconButton("loop", "repeat", right, top, size, Prefs.data.loop, true, this::toggleLoop).tip(Prefs.data.loop ? "Stop at the end" : "Play it again and again");
  }

  private float divider(float x, float cy) {
    ui.rect(x, cy - 8, ui.px, 16, 0x26FFFFFF);
    return x + 9;
  }

  private Menu viewMenu() {
    String[] names = {"HUD", "Hand", "Chat", "Scoreboard", "Name tags", "Particles", "Crosshair", "Open menus"};
    int[] at = {0, 11, 2, 3, 9, 10, 8, 12};
    Menu menu = new Menu(this).least(130);
    for (int i = 0; i < at.length; i++) {
      int index = at[i];
      menu.tick(names[i], () -> panel.shows(index), () -> index == 0 || !ExportPanel.partOfHud(index) || panel.shows(0), () -> panel.flip(index));
    }
    menu.line();
    menu.tick("Motion blur", () -> Prefs.data.export.blur, () -> true, () -> {
      Prefs.data.export.blur = !Prefs.data.export.blur;
      if (Prefs.data.export.blur) Prefs.data.export.resampling = false;
      panel.changed();
    });
    menu.tick("Color Grading", panel::graded, () -> true, panel::flipColors);
    return menu;
  }

  private void loop() {
    Project p = looped = desk.now();
    desk.session.loop(!Prefs.data.loop || p.duration() == 0 ? null : p.range == null ? new Span(0, p.duration()) : p.range);
  }

  private void toggleLoop() {
    Prefs.data.loop = !Prefs.data.loop;
    Prefs.save();
    looped = null;
  }

  private void mute() {
    Prefs.data.muted = !Prefs.data.muted;
    Prefs.save();
    if (desk.session != null) desk.session.muted(Prefs.data.muted);
  }

  private void snap() {
    Prefs.data.snap = !Prefs.data.snap;
    Prefs.save();
  }

  void togglePlay() {
    if (desk.session == null) return;
    if (desk.session.playing()) desk.session.pause();
    else {
      desk.session.rate(playRate);
      desk.session.play();
      line.follow();
    }
  }

  /**
   * Shuttle with J and L.
   *
   * <p>The same direction doubles the speed, and the other one first slows down.
   */
  private void shuttle(int way) {
    PlayerSession s = desk.session;
    if (s == null) return;
    double rate = s.playing() ? s.rate() : 0;
    if (rate == 0) rate = way;
    else if (rate * way > 0) rate = Math.max(-8, Math.min(8, rate * 2));
    else rate = Math.abs(rate) <= 1 ? way : rate / 2;
    s.rate(rate);
    s.play();
    line.follow();
  }

  private void still() {
    if (desk.session != null) desk.session.pause();
  }

  private void step(int ticks) {
    still();
    desk.seek(desk.tick() + ticks);
    line.follow();
  }

  private void mark(int way) {
    if (!desk.jumpMark(way)) return;
    line.follow();
  }

  void selected() {
    if (Prefs.data.inspector && !exportOpen) inspecting = true;
  }

  void showInspector() {
    inspecting = true;
    exportPanel(false);
    Prefs.data.inspector = true;
    Prefs.save();
  }

  void hideInspector() {
    inspecting = false;
    Prefs.data.inspector = false;
    Prefs.save();
  }

  void editTitle() {
    showInspector();
    inspector.focusTitle(ui);
  }

  void shelf(boolean open) {
    shelved = open;
    Prefs.data.shelf = open;
    Prefs.save();
  }

  void exportPanel(boolean open) {
    exportOpen = open;
    if (!open && panel != null) panel.moving = false;
  }

  /**
   * Invoked when the look of the project may have changed.
   */
  void styled() {
    if (panel != null) panel.shown();
  }

  ExportPanel exportPanel() {
    return panel;
  }

  Exporting exporting() {
    return exporting;
  }

  void add(LibraryItem item, int slot) {
    int index = slot < 0 ? desk.now().clips.size() : slot;
    if (!desk.edit(Edits.addClip(desk.now(), index, item))) return;
    desk.selectClip(desk.now().clips.get(index).id);
    desk.seek(desk.now().clipStart(index));
    line.follow();
  }

  void showFile(SourceId source) {
    Desktop.show(Replays.engine().library().file(source));
  }

  /**
   * Pick another file for the clips whose own one is gone.
   */
  void relink(SourceId missing, float x, float y) {
    Menu menu = new Menu(this).least(200);
    for (LibraryItem item : Replays.engine().library().items())
      if (item.playable()) menu.item(Sources.shown(item), item.kind == LibraryItem.Kind.CLIP ? "film" : "video", Words.length(item.endTick - item.startTick), true, () -> {
        if (desk.edit(Edits.relink(desk.now(), missing, item))) say("The clip uses this file now");
      });
    menu.line();
    menu.item("Open the clips folder", "folder", null, true, () -> Desktop.open(Folders.clips()));
    open(menu.at(x, y));
  }

  void export() {
    if (exporting.busy()) return;
    ReplayError problem = panel.estimate(ui).problem;
    if (problem != null && problem.code != ReplayError.Code.FFMPEG_MISSING) {
      exportPanel(true);
      warn(Words.error(problem));
      return;
    }
    still();
    if (desk.flying()) view.fly(false);
    desk.save();
    exporting.start(desk.settled(), panel.settings());
  }

  private void askToStop() {
    exporting.askToStop(null);
  }

  /**
   * Draw the strip under the picture while a video is made and when it is done.
   */
  private void exportView(float y) {
    float w = Math.min(560, ui.w - 40), x = (ui.w - w) / 2;
    boolean done = exporting.stage == Exporting.Stage.DONE, failed = exporting.stage == Exporting.Stage.FAILED;
    ui.block("export view", 0, y, ui.w, ui.h - y);
    float turned = ui.ease("export done", 4, done ? 1 : 0, Look.PAGE);
    if (done) {
      ui.fade *= turned;
      String saved = exporting.file == null ? "" : exporting.file.getName();
      ui.icon("check", x, y + 9, 16, Look.GOOD);
      ui.text(ui.trim("§l" + exporting.doing(), w - 24, 12), x + 24, y + 11, 12, Look.TEXT);
      String note = exporting.warnings.isEmpty() ? "" : "  \u00B7  " + Words.warnings(exporting.warnings);
      ui.text(ui.trim(saved + ", " + Words.bytes(exporting.bytes) + note, w - 24, 9.5F), x + 24, y + 26, 9.5F, exporting.warnings.isEmpty() ? Look.MUTED : Look.WARN);
      if (!exporting.warnings.isEmpty()) ui.zone("export notes", x + 24, y + 19, w - 24, 14).tip(Words.warnings(exporting.warnings));
      float at = x;
      float bw = ui.buttonWidth("Show in folder", "folder") + 8;
      ui.button("show file", "Show in folder", "folder", at, y + 42, bw, 23, Ui.PRIMARY, true, exporting::show);
      at += bw + 6;
      bw = ui.buttonWidth(exporting.copied == 2 ? "Copied" : "Copy file", "copy") + 6;
      ui.button("copy file", exporting.copied == 2 ? "Copied" : "Copy file", exporting.copied == 2 ? "check" : "copy", at, y + 42, bw, 23, Ui.RAISED, exporting.copied != 1, exporting::copy)
          .tip("Paste it into a chat with Ctrl+V");
      bw = ui.buttonWidth("Back to editing", null) + 8;
      ui.button("back to editing", "Back to editing", null, x + w - bw, y + 42, bw, 23, Ui.RAISED, true, exporting::clear).tip("Back to editing", "Esc");
      return;
    }
    if (failed) {
      ui.icon("triangle-alert", x, y + 9, 16, Look.WARN);
      ui.text("§lNot exported", x + 24, y + 11, 12, Look.TEXT);
      String detail = exporting.error == null || exporting.error.detail.isEmpty() ? "" : ": " + exporting.error.detail.trim().replaceAll("\\s+", " ");
      ui.text(ui.trim(exporting.doing() + detail, w - 24, 9.5F), x + 24, y + 26, 9.5F, Look.MUTED);
      ui.button("again", "Try again", "refresh-cw", x, y + 42, ui.buttonWidth("Try again", "refresh-cw", 96), 23, Ui.PRIMARY, true, exporting::again);
      float bw = ui.buttonWidth("Back to editing", null) + 8;
      ui.button("back to editing", "Back to editing", null, x + w - bw, y + 42, bw, 23, Ui.RAISED, true, exporting::clear);
      return;
    }
    float progress = exporting.progress();
    ui.text("§l" + exporting.doing(), x, y + 13, 12, Look.TEXT);
    String percent = progress < 0 ? "" : T.percent(String.valueOf((int) (progress * 100))), left = exporting.left();
    float right = x + w;
    ui.digits(percent, right - ui.digitsWidth(percent, 12), y + 13, 12, Look.TEXT);
    if (!left.isEmpty()) ui.digits(left, right - ui.digitsWidth(percent, 12) - 12 - ui.digitsWidth(left, 9.5F), y + 13, 9.5F, Look.MUTED);
    ui.progress("export", x, y + 28, w, 4, progress);
    ExportJob job = exporting.job();
    ExportProgress status = job == null ? null : job.status();
    String detail = "";
    if (exporting.stage == Exporting.Stage.DOWNLOADING) {
      FfmpegSetup.Offer offer = Replays.engine().ffmpeg().offer();
      if (offer != null) detail = T.f("%s of %s. The export goes on after that", Words.bytes((long) (Math.max(0, progress) * offer.bytes)), Words.bytes(offer.bytes));
    } else if (status != null && status.frames > 0 && status.phase == ExportProgress.Phase.RENDERING)
      detail = T.f("Frame %d of %d", status.frame, status.frames) + (status.clips > 1 ? ", " + T.f("clip %d of %d", status.clip + 1, status.clips) : "")
          + (status.framesPerSecond > 0 ? ", " + Math.round(status.framesPerSecond) + " FPS" : "") + (status.bytesWritten > 0 ? ", " + Words.bytes(status.bytesWritten) : "");
    float cw = ui.buttonWidth("Cancel", "x", 76);
    ui.digits(ui.trim(detail, w - cw - 8, 9.5F), x, y + 53, 9.5F, Look.MUTED);
    ui.button("cancel export", "Cancel", "x", right - cw, y + 42, cw, 23, Ui.RAISED, true, this::askToStop).tip("Cancel", "Esc");
  }

  @Override
  protected float toastBottom() {
    return desk == null ? ui.h - 14 : ui.h - lineHeight() - BAR - 10;
  }

  @Override
  protected boolean mousePressed(int button) {
    if (Viewport.grabbed()) return true;
    if (button == 2 && line != null) {
      line.pan(true);
      return true;
    }
    return false;
  }

  @Override
  protected void mouseLetGo(int button) {
    if (button == 2 && line != null) line.pan(false);
  }

  @Override
  protected boolean wheelTurned(float notches) {
    if (!Viewport.grabbed() || desk == null || !desk.flying()) return false;
    view.wheel(notches);
    return true;
  }

  private void escape() {
    if (exporting.busy()) {
      askToStop();
      return;
    }
    if (exporting.stage != Exporting.Stage.IDLE) exporting.clear();
    else if (ui.abandon()) {
      // what is being dragged goes back to where it was
      if (desk == null) return;
      line.cancelDrag();
      view.cancelDrag();
      shelf.putBack();
      desk.revert();
    }
    else if (Viewport.grabbed()) view.grab(false);
    else if (desk != null && desk.flying()) view.fly(false);
    else if (line != null && line.blade) line.blade = false;
    else if (panel != null && panel.moving) panel.moving = false;
    else if (exportOpen) exportPanel(false);
    else if (desk != null && !desk.empty()) desk.nothing();
    else leave();
  }

  @Override
  protected boolean placed(int key) {
    return Viewport.grabbed() && Viewport.takes(key);
  }

  @Override
  protected void key(char typed, int key, boolean repeat) {
    if (key == Keyboard.KEY_ESCAPE) {
      if (!repeat) escape();
      return;
    }
    if (desk == null || leaving || parting || exporting.stage != Exporting.Stage.IDLE) return;
    // a change now would be lost when the drag ends
    if (ui.dragging() && !line.scrubbing()) return;
    if (Viewport.grabbed()) {
      if (Viewport.takes(key)) return;
      if (key == Keyboard.KEY_R && desk.session != null) {
        desk.session.freeCamera().level();
        return;
      }
    }
    if (typed == '?') {
      view.grab(false);
      ask(new Shortcuts(this));
      return;
    }
    if (ui.ctrl && !ui.alt) command(key);
    else if (ui.shift && shifted(key)) return;
    else plain(typed, key, repeat);
  }

  private void command(int key) {
    switch (key) {
      case Keyboard.KEY_Z: desk.undo(ui.shift); break;
      case Keyboard.KEY_Y: desk.undo(true); break;
      case Keyboard.KEY_C: if (desk.copy()) say("Copied"); break;
      case Keyboard.KEY_X: if (desk.copy()) desk.delete(); break;
      case Keyboard.KEY_V: desk.paste(); break;
      case Keyboard.KEY_D:
        if (desk.chosenClip() != null) desk.duplicate(desk.chosenClip().id);
        else if (desk.chosenTitle() != null) desk.duplicate(desk.chosenTitle());
        break;
      case Keyboard.KEY_A:
        desk.nothing();
        desk.clips.addAll(desk.all());
        break;
      case Keyboard.KEY_K: case Keyboard.KEY_B: desk.split(desk.tick()); break;
      case Keyboard.KEY_E: case Keyboard.KEY_M: export(); break;
      case Keyboard.KEY_S: save(); break;
      case Keyboard.KEY_EQUALS: case Keyboard.KEY_ADD: line.zoom(2, -1); break;
      case Keyboard.KEY_MINUS: case Keyboard.KEY_SUBTRACT: line.zoom(0.5F, -1); break;
      case Keyboard.KEY_DELETE: case Keyboard.KEY_BACK:
        if (desk.edit(new Project(desk.now().name, null, null, null, desk.now().nextId, desk.now().style))) say("Timeline cleared", "trash-2", Look.MUTED, "Undo", () -> desk.undo(false));
        break;
      default:
    }
  }

  private boolean shifted(int key) {
    switch (key) {
      case Keyboard.KEY_I: desk.range(true); return true;
      case Keyboard.KEY_O: desk.range(false); return true;
      case Keyboard.KEY_X: desk.edit(Edits.range(desk.now(), null)); return true;
      case Keyboard.KEY_Z: line.fit(); return true;
      case Keyboard.KEY_LEFT: step(-20); return true;
      case Keyboard.KEY_RIGHT: step(20); return true;
      default: return false;
    }
  }

  private void plain(char typed, int key, boolean repeat) {
    switch (key) {
      case Keyboard.KEY_SPACE: case Keyboard.KEY_K: if (!repeat) togglePlay(); break;
      case Keyboard.KEY_J: if (!repeat) shuttle(-1); break;
      case Keyboard.KEY_L: if (!repeat) shuttle(1); break;
      case Keyboard.KEY_LEFT: case Keyboard.KEY_COMMA: step(-1); break;
      case Keyboard.KEY_RIGHT: case Keyboard.KEY_PERIOD: step(1); break;
      case Keyboard.KEY_UP: still(); desk.jumpEdit(-1); line.follow(); break;
      case Keyboard.KEY_DOWN: still(); desk.jumpEdit(1); line.follow(); break;
      case Keyboard.KEY_PRIOR: mark(-1); break;
      case Keyboard.KEY_NEXT: mark(1); break;
      case Keyboard.KEY_HOME: desk.seek(0); line.follow(); break;
      case Keyboard.KEY_END: desk.seek(desk.now().duration()); line.follow(); break;
      case Keyboard.KEY_S: if (!repeat) desk.split(desk.tick()); break;
      case Keyboard.KEY_B: case Keyboard.KEY_C: line.blade = true; break;
      case Keyboard.KEY_A: case Keyboard.KEY_V: line.blade = false; break;
      case Keyboard.KEY_Q: if (!repeat) desk.trimTo(true); break;
      case Keyboard.KEY_W: if (!repeat) desk.trimTo(false); break;
      case Keyboard.KEY_DELETE: case Keyboard.KEY_BACK: desk.delete(); break;
      case Keyboard.KEY_T: if (!repeat) desk.addTitle(desk.tick()); break;
      case Keyboard.KEY_F: if (!repeat && desk.session != null) view.fly(!desk.flying()); break;
      case Keyboard.KEY_I: if (!repeat) desk.addKey(); break;
      case Keyboard.KEY_LBRACKET: desk.jumpKey(-1); line.follow(); break;
      case Keyboard.KEY_RBRACKET: desk.jumpKey(1); line.follow(); break;
      case Keyboard.KEY_N: snap(); break;
      case Keyboard.KEY_M: mute(); break;
      case Keyboard.KEY_BACKSLASH: line.fit(); break;
      case Keyboard.KEY_EQUALS: case Keyboard.KEY_ADD: line.zoom(2, -1); break;
      case Keyboard.KEY_MINUS: case Keyboard.KEY_SUBTRACT: line.zoom(0.5F, -1); break;
      case Keyboard.KEY_TAB:
        if (exportOpen) exportPanel(false);
        else if (inspecting) hideInspector();
        else showInspector();
        break;
      default:
        // these are where the keys sit elsewhere on the keyboard
        if (typed == '+') line.zoom(2, -1);
        else if (typed == '-') line.zoom(0.5F, -1);
        else if (typed == '\\') line.fit();
        else if (typed == '[') desk.jumpKey(-1);
        else if (typed == ']') desk.jumpKey(1);
    }
  }
}
