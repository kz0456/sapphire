package dev.replay.ui;

import dev.replay.api.Clip;
import dev.replay.api.EncoderInfo;
import dev.replay.api.EngineSettings;
import dev.replay.api.ExportEstimate;
import dev.replay.api.ExportSettings.Codec;
import dev.replay.api.ExportSettings.Colour;
import dev.replay.api.ExportSettings.Container;
import dev.replay.api.ExportSettings;
import dev.replay.api.FfmpegSetup;
import dev.replay.api.Grade;
import dev.replay.api.LibraryItem;
import dev.replay.api.Project;
import dev.replay.api.ReplayError;
import dev.replay.api.Replays;
import dev.replay.api.SourceDetails;
import dev.replay.api.Spot;
import dev.replay.api.Style;
import dev.replay.api.ViewOptions;
import dev.replay.render.Foreign;
import dev.replay.ui.kit.ClipsScreen;
import dev.replay.ui.kit.Look;
import dev.replay.ui.kit.Menu;
import dev.replay.ui.kit.Ui;
import dev.sapphire.replay.ReplayMods;
import dev.sapphire.text.T;
import dev.sui.Sui;
import dev.sui.feature.colorgrading.ColorGradingModule;
import dev.sui.gui.SapphireSheet;
import dev.sui.hud.AbstractHudModule;
import dev.sui.hud.HudManager;
import dev.sui.hud.HudSpace;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The settings of the video, along with what it will need and the button that makes it.
 */
final class ExportPanel {
  private static final String[] SHAPES = {"WIDE", "TALL", "SQUARE", "CLASSIC", "ORIGINAL"}, SHAPE_NAMES = {"16:9", "9:16", "1:1", "4:3", "Rec."};
  private static final float[] SHAPE = {16 / 9F, 9 / 16F, 1, 4 / 3F};
  private static final int[] EDGES = {720, 1080, 1440, 2160}, FPS = {30, 60, 120, 240};

  /**
   * The frame rates to resample from, in rising order.
   */
  static final int[] RESAMPLE = {240, 480, 960};
  private static final long[] TARGETS = {20_000_000L, 50_000_000L, 100_000_000L, 1_000_000_000L};
  private static final String[] FITS = {"Fits Discord without Nitro", "Fits Discord with Nitro Basic", "Fits a boosted Discord server", "Fits Discord with Nitro"};
  private static final String[] CODECS = {"H.264", "HEVC", "AV1", "VP9", "ProRes", "FFV1"};
  private static final String[] COLOURS = {"4:2:0", "4:2:2", "4:4:4", "4:2:0, 10 bit", "4:2:2, 10 bit", "4:4:4, 10 bit"};

  /**
   * The labels, in the order of {@link ViewOptions}.
   */
  private static final String[] SHOWN = {"HUD", "Sapphire HUD", "Chat", "Scoreboard", "Boss bar", "Titles", "Action bar", "Hotbar", "Crosshair",
      "Name tags", "Particles", "Hand", "Open menus", "Mouse pointer", "HUD with a free camera"};

  /**
   * The parts in the list, with the most wanted first.
   */
  private static final int[] PARTS = {2, 3, 9, 10, 8, 7, 4, 5, 6, 1, 12, 13};

  private final ClipsScreen screen;
  private final Exporting exporting;

  /**
   * The open project, or null when the settings are for several projects, which keep their own look.
   */
  private final Desk desk;
  private final Supplier<Project> project;
  private final Looks looks = new Looks();
  Runnable close = () -> { }, export = () -> { };

  /**
   * Whether the boxes of the HUD can be moved on the picture.
   */
  boolean moving;
  private boolean comparing;
  private Grade lastColors;
  private final Form form = new Form();
  private List<EncoderInfo> encoders;
  private boolean asked;
  private ExportEstimate estimate;
  private Project estimatedFor;
  private ExportSettings estimatedWith;
  private long estimatedAt;

  ExportPanel(ClipsScreen screen, Exporting exporting, Desk desk, Supplier<Project> project) {
    this.screen = screen;
    this.exporting = exporting;
    this.desk = desk;
    this.project = project;
  }

  private float original(Project of) {
    if (of != null) for (Clip clip : of.clips) {
      SourceDetails details = Sources.details(clip.source);
      if (details != null && details.recordedHeight > 0) return details.recordedWidth / (float) details.recordedHeight;
    }
    return Picture.window();
  }

  /**
   * Returns the width of the video divided by its height.
   */
  float shape() {
    return shape(project.get());
  }

  private float shape(Project of) {
    int i = Arrays.asList(SHAPES).indexOf(Prefs.data.export.shape);
    return i < 0 || i == 4 ? original(of) : SHAPE[i];
  }

  private void size(String shape, int edge, Project of) {
    Prefs.Export e = Prefs.data.export;
    e.shape = shape;
    float ratio = shape(of);
    e.width = Math.round((ratio >= 1 ? edge * ratio : edge) / 2) * 2;
    e.height = Math.round((ratio >= 1 ? edge : edge / ratio) / 2) * 2;
  }

  ExportSettings settings() {
    return settings(project.get());
  }

  /**
   * Returns the settings for a project, with its own look and the shape it was recorded in if that is wanted.
   */
  ExportSettings settings(Project of) {
    Prefs.Export e = Prefs.data.export;
    if (e.shape.equals("ORIGINAL")) size(e.shape, Math.min(e.width, e.height), of);
    return Prefs.export(of == null ? Prefs.style() : Prefs.style(of));
  }

  private Style look() {
    return Prefs.style(desk.now());
  }

  /**
   * Change how the picture of the project looks.
   *
   * @param merge A key. Changes with the same one within a second become a single step for undo.
   * @param done Whether this is no longer being dragged.
   */
  void look(Style next, String merge, boolean done) {
    if (!done) {
      desk.live(desk.now().withStyle(next));
      return;
    }
    Prefs.remember(Prefs.style(desk.settled()), next);
    desk.edit(desk.now().withStyle(next), merge);
  }

  private void view(ViewOptions next) {
    look(look().withView(next), null, true);
  }

  /**
   * Show or hide a part of the picture, in the order of {@link ViewOptions}.
   */
  void flip(int part) {
    boolean[] parts = Prefs.parts(look().view);
    parts[part] = !parts[part];
    view(Prefs.with(look().view, parts));
  }

  boolean shows(int part) {
    return Prefs.parts(look().view)[part];
  }

  void changed() {
    Prefs.save();
    shown();
  }

  /**
   * Update the preview, which also happens while a slider moves.
   */
  void shown() {
    if (desk == null || desk.session == null) return;
    ExportSettings s = settings();
    desk.session.view(s.view);
    desk.session.style(comparing ? s.withGrade(null) : s);
  }

  private void slid(boolean done) {
    if (done) changed();
    else shown();
  }

  private static int index(long[] values, long value) {
    for (int i = 0; i < values.length; i++) if (values[i] == value) return i;
    return -1;
  }

  private static int index(int[] values, int value) {
    for (int i = 0; i < values.length; i++) if (values[i] == value) return i;
    return -1;
  }

  private void encoders() {
    FfmpegSetup ffmpeg = Replays.engine().ffmpeg();
    if (ffmpeg.state() == FfmpegSetup.State.UNKNOWN && !asked) {
      asked = true;
      ffmpeg.search().onEnd(done -> asked = false);
    }
    if (ffmpeg.state() != FfmpegSetup.State.FOUND || encoders != null || asked) return;
    asked = true;
    Replays.engine().exporter().encoders().onEnd(done -> encoders = done.result() == null ? Collections.<EncoderInfo>emptyList() : done.result());
  }

  private EncoderInfo encoder(String name) {
    if (encoders != null) for (EncoderInfo e : encoders) if (e.name.equals(name)) return e;
    return null;
  }

  /**
   * Choose a codec.
   *
   * <p>The file type, colors and encoder follow it.
   */
  private void codec(Codec codec, EncoderInfo with) {
    Prefs.Export e = Prefs.data.export;
    e.codec = codec.name();
    e.encoder = with == null ? "" : with.name;
    e.pick = with == null;
    if (!codec.fits(Container.valueOf(e.container))) for (Container c : Container.values()) if (codec.fits(c)) {
      e.container = c.name();
      break;
    }
    if (e.rate.equals("LOSSLESS") && (!codec.canBeLossless() || with != null && !with.canBeLossless())) e.rate = "CQP";
    java.util.Set<Colour> can = java.util.EnumSet.noneOf(Colour.class);
    if (with != null) can.addAll(with.colours);
    else if (encoders != null) for (EncoderInfo one : encoders) if (one.works && one.codec == codec) can.addAll(one.colours);
    if (!can.isEmpty() && !can.contains(Colour.valueOf(e.colour))) e.colour = can.iterator().next().name();
    changed();
  }

  /**
   * Follow the button that shows the picture without its colors.
   */
  void compare(Ui ui) {
    boolean held = ui.pressing(Ui.key("form", "compare"));
    if (held == comparing) return;
    comparing = held;
    shown();
  }

  void release() {
    looks.free();
  }

  /**
   * Returns the estimate for the export.
   *
   * <p>It is updated when something changed and otherwise once a second, as other programs fill the disk too.
   */
  ExportEstimate estimate(Ui ui) {
    Project p = desk.now();
    ExportSettings s = settings();
    if (estimate != null && p.equals(estimatedFor) && s.equals(estimatedWith) && System.nanoTime() - estimatedAt < 1_000_000_000L) return estimate;
    estimatedFor = p;
    estimatedWith = s;
    estimatedAt = System.nanoTime();
    return estimate = Replays.engine().exporter().estimate(p, s);
  }

  void draw(Ui ui, float x, float y, float w, float h) {
    ui.text("§lExport", x + 12, y + 17, 11, Look.TEXT);
    ui.iconButton("export panel x", "x", x + w - 28, y + 7, 20, false, true, close).tip("Close", "Esc");
    ui.rect(x, y + 33, w, ui.px, Look.LINE);
    boolean gone = PackNames.anyMissing(desk.now());
    float foot = gone ? 87 : 74;
    rows(ui, x, y + 34, w, h - 34 - foot);
    foot(ui, x, y + h - foot, w, gone);
  }

  /**
   * Draw the settings. The shape, size and frame rate are always open, and the other parts each are a line that opens.
   */
  void rows(Ui ui, float x, float y, float w, float h) {
    encoders();
    Prefs.Export e = Prefs.data.export;
    Codec codec = Codec.valueOf(e.codec);
    form.begin(ui, x, y, w, h);
    int edge = Math.min(e.width, e.height);
    form.choice("shape", "Shape", SHAPE_NAMES, Arrays.asList(SHAPES).indexOf(e.shape), "Wide, tall, square, classic or as recorded", i -> {
      size(SHAPES[i], edge, project.get());
      changed();
    });
    form.choice("size", "Size", new String[] {"720p", "1080p", "1440p", "4K"}, index(EDGES, edge), "The short side of the video", i -> {
      size(e.shape, EDGES[i], project.get());
      changed();
    });
    form.number("fps", T.in("clips", "Frame rate"), (double) e.fpsNum / e.fpsDen, 3, 1, form.x, form.w, (v, done) -> {
      ExportSettings s = settings().withFps(Math.abs(v - Math.rint(v)) < 0.001 ? (int) Math.rint(v) : (int) Math.round(v * 1001), Math.abs(v - Math.rint(v)) < 0.001 ? 1 : 1001);
      e.fpsNum = s.fpsNum;
      e.fpsDen = s.fpsDen;
      changed();
    });
    form.row(24);
    fps("fps chips", null, e, null);
    if (fps(e) > 120) form.note("Most players show 60. More makes the file larger.");
    form.rule();
    if (card("resample", "Resample", e.resamples() ? e.resampleFps + " \u2192 " + Words.number(fps(e), 2) : "Off", e.resamples())) {
      resample(ui, e);
      form.endCard();
    }
    int blur = !e.blur ? 0 : e.unity ? 3 : e.phosphor ? 2 : 1;
    String[] blurs = {"Off", "Camera", "Phosphor", "Unity"};
    if (card("blur", "Motion blur", blurs[blur], blur > 0)) {
      blur(e, blurs, blur);
      form.endCard();
    }
    if (desk != null) {
      Grade grade = look().grade;
      int look = look(grade);
      String name = look == 0 ? "Off" : look < 0 ? T.in("colors", "Own") : T.in("look", (String) ColorGradingModule.LOOKS[look][0]);
      if (card("color", "Color Grading", name, look != 0)) {
        color(ui, grade, look);
        form.endCard();
      }
      if (card("hud", "HUD", hud(), false)) {
        hud(e);
        form.endCard();
      }
    }
    if (card("sound", "Sound", e.sound ? "On" : "Off", false)) {
      form.toggle("sound", "Sound", e.sound, null, () -> {
        e.sound = !e.sound;
        changed();
      });
      if (e.sound) form.slider("audio", "Sound quality", e.audioKbps + " kbit/s", (e.audioKbps - 64) / 448F, null, (f, done) -> {
        e.audioKbps = 64 + Math.round(f * 14) * 32;
        if (done) changed();
      });
      form.endCard();
    }
    if (card("quality", "Quality", quality(e, codec), false)) {
      quality(ui, e, codec);
      form.endCard();
    }
    if (card("file", "File", e.container + ", " + CODECS[codec.ordinal()], false)) {
      file(e, codec);
      form.endCard();
    }
    form.end();
  }

  private boolean card(String id, String name, String value, boolean on) {
    java.util.Set<String> open = Prefs.data.export.open;
    return form.card(id, name, value, on, open.contains(id), () -> {
      if (!open.remove(id)) open.add(id);
      else if (id.equals("hud")) moving = false;
      Prefs.save();
    });
  }

  private static double fps(Prefs.Export e) {
    return (double) e.fpsNum / e.fpsDen;
  }

  private void fps(String id, String label, Prefs.Export e, String[] why) {
    form.choice(id, label, new String[] {"30", "60", "120", "240"}, e.fpsDen == 1 ? index(FPS, e.fpsNum) : -1, why, null, i -> {
      e.fpsNum = FPS[i];
      e.fpsDen = 1;
      changed();
    });
  }

  private void resample(Ui ui, Prefs.Export e) {
    boolean on = e.resamples();
    String[] draws = new String[4], videos = new String[4];
    for (int i = 0; i < 3; i++) if (RESAMPLE[i] <= fps(e)) draws[i + 1] = "The video has as many frames";
    for (int i = 0; i < 4; i++) if (on && FPS[i] >= e.resampleFps) videos[i] = "There would be nothing to blend";
    form.choice("resample", "Draw at", new String[] {"Off", "240", "480", "960"}, on ? index(RESAMPLE, e.resampleFps) + 1 : 0, draws,
        "Frames per second before blending. More is smoother and slower", i -> {
          e.resampling = i > 0;
          if (i > 0) {
            e.resampleFps = RESAMPLE[i - 1];
            e.blur = false;
          }
          changed();
        });
    fps("resample video", "Video at", e, videos);
    if (!on) return;
    int drawn = (int) Math.max(1, Math.round(e.resampleFps / fps(e)));
    float one = 24, gap = 1, room = form.w - one - 24, cell = (room - gap * (drawn - 1)) / drawn, top = ui.snap(form.y + 2);
    for (int i = 0; i < drawn; i++) {
      float left = ui.snap(form.x + i * (cell + gap));
      ui.rect(left, top, Math.max(ui.px, ui.snap(form.x + i * (cell + gap) + cell) - left), 14, 0x8C4F8DFF);
    }
    ui.icon("chevron-right", form.x + room + 6.5F, top + 1.5F, 11, Look.ACCENT_SOFT);
    ui.fill(form.x + form.w - one, top, one, 14, 2, Look.ACCENT);
    String into = T.t("1 video frame");
    ui.text(ui.trim(T.n(drawn, "%d drawn frame / %d drawn frames"), form.w - ui.width(into, 9.5F) - 8, 9.5F), form.x, top + 22, 9.5F, Look.MUTED);
    ui.right(into, form.x + form.w, top + 22, 9.5F, Look.MUTED);
    form.row(34);
  }

  private void blur(Prefs.Export e, String[] names, int now) {
    form.choice("blur kind", null, names, now, null, i -> {
      e.blur = i > 0;
      e.phosphor = i == 2;
      e.unity = i == 3;
      if (i > 0) e.resampling = false;
      changed();
    });
    if (now == 1) {
      form.slider("shutter", "Shutter", e.shutter + "\u00B0", (e.shutter - 15) / 345F, "How long the blur is. 180\u00B0 looks like film", (f, done) -> {
        e.shutter = 15 + Math.round(f * 69) * 5;
        slid(done);
      });
      form.slider("samples", "Frames per picture", String.valueOf(e.blurSamples), (e.blurSamples - 2) / 62F, "More is smoother and slower", (f, done) -> {
        e.blurSamples = 2 + Math.round(f * 62);
        slid(done);
      });
    }
    if (now == 2) form.slider("phosphor", T.in("clips", "Strength"), String.valueOf(e.glow), (e.glow - 1) / 9F, "The trails of Sapphire's Phosphor. 10 is the longest", (f, done) -> {
      e.glow = 1 + Math.round(f * 9);
      slid(done);
    });
    if (now == 3) form.slider("unity", T.in("clips", "Strength"), String.valueOf(e.smear), (e.smear - 1) / 9F, "Smears the world while the camera moves. 10 is the longest", (f, done) -> {
      e.smear = 1 + Math.round(f * 9);
      slid(done);
    });
  }

  /**
   * Returns which look has these colors, where 0 leaves them alone and -1 is none of them.
   */
  private static int look(Grade grade) {
    if (grade == null) return 0;
    for (int i = 0; i < ColorGradingModule.LOOKS.length; i++) if (Arrays.equals(ColorGradingModule.look(i), grade.sliders())) return i;
    return -1;
  }

  boolean graded() {
    return look(look().grade) != 0;
  }

  /**
   * Turn the colors off, or back to what they were.
   */
  void flipColors() {
    Grade now = look().grade;
    if (graded()) lastColors = now;
    Grade live = Prefs.live();
    look(look().withGrade(graded() ? null : lastColors != null ? lastColors : live != null && !live.neutral() ? plain(live.sliders()) : plain(ColorGradingModule.look(1))),
        null, true);
  }

  private static Grade plain(int[] v) {
    Grade grade = new Grade(v[0], v[1], v[2], v[3], v[4], v[5], false, false);
    return grade.neutral() ? null : grade;
  }

  private void color(Ui ui, Grade grade, int chosen) {
    Clip clip = desk.clip();
    if (clip == null && !desk.now().clips.isEmpty()) clip = desk.now().clips.get(0);
    LibraryItem item = clip == null ? null : Sources.item(clip.source);
    if (item != null) looks.of(item.id, item.thumbnailTick);
    float cell = form.cell(4), tall = 34;
    for (int i = 0; i < ColorGradingModule.LOOKS.length; i++) {
      int index = i;
      Object id = Ui.key("export look", i);
      float x = form.third(i % 4, 4), y = form.y + i / 4 * (tall + 5), t = ui.hot(id), on = ui.lit(id, i == chosen);
      if (!looks.draw(ui, i, x, y, cell, tall, 4)) ui.fill(x, y, cell, tall, 4, 0xFF0C0E12);
      String name = ui.trim(i == 0 ? "Off" : T.in("look", (String) ColorGradingModule.LOOKS[i][0]), cell - 6, 9);
      ui.fill(x + 2, y + tall - 14, cell - 4, 12, 3, Look.mix(0xB80B0C10, 0xF02F6FE0, on));
      ui.centered(name, x + cell / 2, y + tall - 8, 9, Look.TEXT);
      ui.outline(x, y, cell, tall, 4, Look.mix(Look.mix(0x2EFFFFFF, 0xA0FFFFFF, t), Look.ACCENT, on));
      ui.zone(id, x, y, cell, tall).click(() -> {
        dev.sui.sapphire.Gfx.click();
        look(look().withGrade(plain(ColorGradingModule.look(index))), null, true);
      });
    }
    form.row(2 * tall + 12);
    int[] v = grade == null ? ColorGradingModule.look(0) : grade.sliders();
    for (int i = 0; i < COLORS.length; i++) {
      int index = i, from = RANGES[i][0], to = RANGES[i][1], step = RANGES[i][2];
      form.slider(Ui.key("color", i), i == 0 ? T.in("colors", COLORS[i]) : COLORS[i], String.valueOf(v[i]), (v[i] - from) / (float) (to - from), TRACKS[i], null, (f, done) -> {
        int[] next = v.clone();
        next[index] = from + Math.round(f * (to - from) / step) * step;
        look(look().withGrade(plain(next)), "color " + index, done);
      });
    }
    form.row(2);
    form.button("compare", "Hold to compare", "eye", ui.pressing(Ui.key("form", "compare")), null, () -> { });
  }

  private static final String[] COLORS = {"Saturation", "Brightness", "Contrast", "Gamma", "Hue", "Temperature"};

  /**
   * The lowest and highest value of each slider and its step, as in the Color Grading mod.
   */
  private static final int[][] RANGES = {{0, 200, 1}, {50, 150, 1}, {50, 150, 1}, {50, 200, 1}, {-180, 180, 5}, {-100, 100, 2}};
  private static final int[][] TRACKS = ColorGradingModule.TRACKS;

  /**
   * Whether a part of the picture is only there with the HUD.
   */
  static boolean partOfHud(int view) {
    return view >= 1 && view <= 8;
  }

  /**
   * Returns how many of a list are left out.
   */
  private static String hidden(int count) {
    return count == 0 ? "Everything" : T.f("%s hidden", count);
  }

  /**
   * Returns the names of the mods of the open replay in the order they are listed in, apart from those that are among the
   * parts and the notice that Clips records, which is in no replay.
   */
  private static List<String> mods(java.util.Collection<String> all) {
    List<String> names = new ArrayList<>();
    for (String name : all) if (!Arrays.asList(SHOWN).contains(name) && !name.equals("Clips")) names.add(name);
    names.sort(Comparator.comparing(SapphireSheet::shown, T.order()));
    return names;
  }

  /**
   * Returns what the line of the HUD says.
   */
  private String hud() {
    ViewOptions view = look().view;
    if (!view.hud) return "Off";
    int count = 0;
    for (String name : mods(ReplayMods.there().keySet())) if (view.sapphireHud && !view.hiddenMods.contains(name)) count++;
    for (String name : mods(ReplayMods.off().keySet())) if (view.sapphireHud && view.addedMods.contains(name) && ReplayMods.off().get(name)) count++;
    return count == 0 ? "On" : T.n(count, "%d mod / %d mods");
  }

  private void part(int i, String tip) {
    form.toggle(Ui.key("view", i), SHOWN[i], shows(i), tip, () -> flip(i));
  }

  private void hud(Prefs.Export e) {
    ViewOptions view = look().view;
    part(0, "Hearts, hotbar, chat and everything else on the screen");
    part(11, null);
    form.gap(4);
    int out = 0;
    for (int i : PARTS) if (!shows(i)) out++;
    form.picker("parts", "What is shown", hidden(out), null, (left, top, bottom, width) -> {
      Menu menu = new Menu(screen).least(width);
      for (int i : PARTS) menu.tick(SHOWN[i], () -> shows(i), () -> shows(0) || !partOfHud(i), () -> flip(i));
      screen.open(menu.under(left, top, bottom));
    });
    boolean boxes = view.hud && view.sapphireHud && desk.session != null;
    if (!boxes) moving = false;
    if (moving && !view.spots.isEmpty()) {
      float w = form.cell(2);
      form.ui.button("hud done", "Done", "check", form.x, form.y, w, 20, Ui.PRIMARY, true, () -> moving = false);
      form.ui.button("hud reset", "Reset", "rotate-ccw", form.third(1, 2), form.y, w, 20, Ui.RAISED, true, () -> view(look().view.withSpots(null)));
      form.row(27);
    } else {
      form.ui.button("hud move", moving ? "Done" : "Move on the picture", moving ? "check" : "move", form.x, form.y, form.w, 20, moving ? Ui.PRIMARY : Ui.RAISED, boxes, () -> moving = !moving)
          .tip(boxes ? null : "The HUD is hidden");
      form.row(27);
    }
    List<String> there = mods(ReplayMods.there().keySet()), off = mods(ReplayMods.off().keySet());
    if (!there.isEmpty() || !off.isEmpty()) form.head("Mods");
    for (String name : there) {
      Object id = Ui.key("mod", name);
      // what is drawn in the world does not need the HUD
      if (!ReplayMods.there().get(name) && !(view.hud && view.sapphireHud)) form.toggleOff(id, SapphireSheet.shown(name), "HUD is hidden");
      else form.toggle(id, SapphireSheet.shown(name), !view.hiddenMods.contains(name), null, () -> view(look().view.withHiddenMods(flipped(look().view.hiddenMods, name))));
    }
    List<String> never = new ArrayList<>();
    for (String name : off) {
      Object id = Ui.key("mod", name);
      if (!ReplayMods.off().get(name)) never.add(name);
      else if (!(view.hud && view.sapphireHud)) form.toggleOff(id, SapphireSheet.shown(name), "HUD is hidden");
      else form.toggle(id, SapphireSheet.shown(name), view.addedMods.contains(name), null, () -> added(name));
    }
    for (String name : never) form.toggleOff(Ui.key("mod", name), SapphireSheet.shown(name), "Not recorded");
    form.head("Picture");
    form.toggle("own fov", "My field of view", view.fov == ViewOptions.Fov.VIEWER, "Instead of the recorded one",
        () -> view(look().view.withFov(view.fov == ViewOptions.Fov.VIEWER ? ViewOptions.Fov.RECORDED : ViewOptions.Fov.VIEWER)));
    boolean lit = view.lights == null ? Foreign.dynamicLights() : view.lights;
    form.toggle("lights", "Dynamic lights", lit, "Held and dropped torches, lava buckets and anything on fire light up what is near them",
        () -> view(look().view.withLights(!lit)));
    part(14, null);
    form.toggle("scale gui", "Scale the HUD with the size", e.scaleGui, "Off: as small as it was on the recorded screen", () -> {
      e.scaleGui = !e.scaleGui;
      changed();
    });
  }

  /**
   * Show or hide a box that was off. Most boxes begin in the same corner, so one that would cover others goes to the next
   * free place.
   */
  private void added(String name) {
    ViewOptions view = look().view, next = view.withAddedMods(flipped(view.addedMods, name));
    HudManager hud = Sui.hud();
    HudSpace space = hud == null ? null : hud.sceneSpace();
    AbstractHudModule module = hud == null ? null : hud.find(name);
    if (next.addedMods.contains(name) && !view.spots.containsKey(name) && space != null && module != null && module.movable()) {
      float[] at = module.bounds(space), to = free(at, (float) space.height);
      if (to != at) {
        float[] place = module.dragged(space, to[0], to[1], false, 0, 0, new ArrayList<>());
        Map<String, Spot> spots = new HashMap<>(view.spots);
        spots.put(name, new Spot((int) place[0], place[1], place[2], place[3]));
        next = next.withSpots(spots);
      }
    }
    view(next);
  }

  /**
   * Returns the nearest place above or below the others that are on the picture, or the same array if it is free already.
   */
  private static float[] free(float[] at, float height) {
    // one that was never filled has no size yet
    float w = Math.max(40, at[2]), h = Math.max(18, at[3]);
    for (boolean down : at[1] + h / 2 > height / 2 ? new boolean[] {false, true} : new boolean[] {true, false}) {
      float y = at[1];
      for (float[] other = covers(at[0], y, w, h); ; other = covers(at[0], y, w, h)) {
        if (other == null) return y == at[1] ? at : new float[] {at[0], y, w, h};
        y = down ? other[1] + other[3] + 2 : other[1] - h - 2;
        if (y < 0 || y + h > height) break;
      }
    }
    return at;
  }

  private static float[] covers(float x, float y, float w, float h) {
    for (float[] b : ReplayMods.drawn().values())
      if (x < b[0] + b[2] && b[0] < x + w && y < b[1] + b[3] && b[1] < y + h) return b;
    return null;
  }

  private static java.util.Set<String> flipped(java.util.Set<String> names, String name) {
    java.util.Set<String> next = new java.util.HashSet<>(names);
    if (!next.remove(name)) next.add(name);
    return next;
  }

  private static String mbps(int kbps) {
    return T.f("%s Mbps", T.number(Words.number(kbps / 1000.0, 1)));
  }

  private static String quality(Prefs.Export e, Codec codec) {
    if (codec == Codec.FFV1) return "Lossless";
    if (e.mode.equals("QUALITY") || !codec.canTargetSize()) return qualities()[ExportSettings.Quality.valueOf(e.quality).ordinal()];
    if (e.mode.equals("SIZE")) return T.f("Under %s", Words.bytes(e.target));
    switch (e.rate) {
      case "CQP": return "CQP " + e.customQuality;
      case "LOSSLESS": return "Lossless";
      default: return e.rate + " " + mbps(e.kbps);
    }
  }

  private static final String[] MODES = {"QUALITY", "SIZE", "CUSTOM"};

  private static String[] qualities() {
    return new String[] {"Small", "Good", T.in("clips", "High"), "Master"};
  }

  private void quality(Ui ui, Prefs.Export e, Codec codec) {
    if (codec == Codec.FFV1) form.note("FFV1 keeps every pixel.");
    else {
      String no = codec.canTargetSize() ? null : T.f("%s only has the four levels", CODECS[codec.ordinal()]);
      int mode = no != null ? 0 : Arrays.asList(MODES).indexOf(e.mode);
      form.choice("quality mode", null, new String[] {"Quality", "File size", T.in("clips", "Custom")}, mode, new String[] {null, no, no}, null, i -> {
        e.mode = MODES[i];
        changed();
      });
      if (mode == 0) form.choice("quality", null, qualities(), ExportSettings.Quality.valueOf(e.quality).ordinal(), null, i -> {
        e.quality = ExportSettings.Quality.values()[i].name();
        changed();
      });
      else if (mode == 1) size(e);
      else rate(e, codec);
    }
    form.toggle("supersample", "Draw at twice the size", e.supersample, "Smoother edges. Takes much longer", () -> {
      e.supersample = !e.supersample;
      changed();
    });
  }

  private void size(Prefs.Export e) {
    form.number("target", "Largest size (MB)", e.target / 1e6, 1, 1, form.x, form.w, (v, done) -> {
      e.target = Math.round(Math.max(1, Math.min(1_000_000, v)) * 1e6);
      changed();
    });
    form.row(24);
    int target = index(TARGETS, e.target);
    form.choice("target chips", null, Arrays.stream(TARGETS).mapToObj(Words::bytes).toArray(String[]::new), target, null, i -> {
      e.target = TARGETS[i];
      changed();
    });
    if (target >= 0) form.note(FITS[target]);
  }

  private void rate(Prefs.Export e, Codec codec) {
    EncoderInfo with = e.pick ? null : encoder(e.encoder);
    String no = codec.canBeLossless() && (with == null || with.canBeLossless()) ? null : T.f("%s cannot be lossless", with == null ? CODECS[codec.ordinal()] : with.name);
    form.choice("rate", "Rate control", new String[] {"CQP", "VBR", "CBR", "Lossless"}, Arrays.asList(Prefs.RATES).indexOf(e.rate), new String[] {null, null, null, no},
        "How the encoder spends its bits, as in OBS", i -> {
          e.rate = Prefs.RATES[i];
          changed();
        });
    if (e.rate.equals("CQP")) {
      int worst = codec.worstLevel();
      form.slider("cqp", "CQ level, lower is better", String.valueOf(Math.min(worst, e.customQuality)), e.customQuality / (float) worst, null, (f, done) -> {
        e.customQuality = Math.round(f * worst);
        slid(done);
      });
    } else if (!e.rate.equals("LOSSLESS")) {
      bits("kbps", "Bitrate (Mbps)", e.kbps, (v, done) -> {
        // the peak keeps its distance
        double times = Math.max(1, (double) e.peakKbps / e.kbps);
        e.kbps = v;
        e.peakKbps = (int) Math.min(MOST_KBPS, Math.round(v * times));
        slid(done);
      });
      if (e.rate.equals("VBR")) bits("peak", "Highest (Mbps)", e.peakKbps, (v, done) -> {
        e.peakKbps = Math.max(e.kbps, v);
        slid(done);
      });
    }
  }

  private static final int LEAST_KBPS = 500, MOST_KBPS = 2_000_000, SLIDER_KBPS = 400_000;

  private interface Bits {
    void to(int kbps, boolean done);
  }

  private void bits(String id, String text, int kbps, Bits set) {
    form.number(id, text, kbps / 1000.0, 1, 1, form.x, form.w, (v, done) -> set.to((int) Math.max(LEAST_KBPS, Math.min(MOST_KBPS, Math.round(v * 1000))), true));
    form.row(25);
    double span = Math.log((double) SLIDER_KBPS / LEAST_KBPS);
    form.slide(Ui.key(id, "slider"), (float) (Math.log((double) kbps / LEAST_KBPS) / span), (f, done) -> {
      double v = LEAST_KBPS * Math.exp(f * span);
      int step = v < 10_000 ? 500 : v < 100_000 ? 1000 : 5000;
      set.to((int) Math.round(v / step) * step, done);
    });
    form.gap(3);
  }

  private void file(Prefs.Export e, Codec codec) {
    form.picker("codec", "Format", CODECS[codec.ordinal()], "H.264 plays everywhere", (left, top, bottom, width) -> {
      Menu menu = new Menu(screen).least(width);
      for (Codec one : Codec.values()) menu.pick(CODECS[one.ordinal()], one == codec, () -> codec(one, null));
      screen.open(menu.under(left, top, bottom));
    });
    form.picker("container", "File type", e.container, null, (left, top, bottom, width) -> {
      Menu menu = new Menu(screen).least(width);
      for (Container one : Container.values()) menu.item(one.name(), one.name().equals(e.container) ? "check" : null, null, codec.fits(one), () -> {
        e.container = one.name();
        changed();
      });
      screen.open(menu.under(left, top, bottom));
    });
    form.picker("encoder", "Encoder", e.pick ? "Automatic" : e.encoder, "Automatic takes the graphics card when it can", (left, top, bottom, width) -> {
      Menu menu = new Menu(screen).least(width);
      menu.pick("Automatic", e.pick, () -> codec(codec, null));
      if (encoders != null) for (EncoderInfo one : encoders) if (one.works) menu.pick(one.name + (one.hardware ? "  (GPU)" : ""), !e.pick && one.name.equals(e.encoder), () -> codec(one.codec, one));
      screen.open(menu.under(left, top, bottom));
    });
    EncoderInfo with = e.pick ? null : encoder(e.encoder);
    form.picker("colour format", "Color", COLOURS[Colour.valueOf(e.colour).ordinal()], "4:2:0 plays everywhere", (left, top, bottom, width) -> {
      Menu menu = new Menu(screen).least(width);
      for (Colour one : Colour.values()) menu.item(COLOURS[one.ordinal()], one.name().equals(e.colour) ? "check" : null, null, with == null || with.colours.contains(one), () -> {
        e.colour = one.name();
        changed();
      });
      screen.open(menu.under(left, top, bottom));
    });
    form.slider("keyframes", "Keyframe every", T.f("%ss", T.number(Words.number(e.keyframes, 1))), (float) (Math.log(e.keyframes / 0.1) / Math.log(600)), "Shorter is easier to edit and larger", (f, done) -> {
      double v = 0.1 * Math.pow(600, f);
      e.keyframes = (float) (v < 2 ? Math.round(v * 10) / 10.0 : Math.round(v));
      if (done) changed();
    });
    form.gap(4);
    form.picker("folder", "Save videos in", T.raw(Words.folder(Replays.engine().exporter().folder())), "Where videos are saved",
        (left, top, bottom, width) -> screen.open(Folders.videosMenu(screen).least(width).under(left, top, bottom)));
    form.toggle("show preview", "Preview while exporting", e.preview, null, () -> {
      e.preview = !e.preview;
      changed();
    });
    form.head("ffmpeg");
    EngineSettings s = Replays.engine().settings();
    form.button("own ffmpeg", "Own ffmpeg", null, false, "Use an ffmpeg from your PC", () -> exporting.choose(() -> {
      encoders = null;
      asked = false;
      screen.say("This ffmpeg works");
    }));
    FfmpegSetup ffmpeg = Replays.engine().ffmpeg();
    form.note(ffmpeg.state() == FfmpegSetup.State.FOUND ? T.f("ffmpeg %s is ready.", ffmpeg.version()) : "ffmpeg is asked for at the first export.");
    if (!s.ffmpegPath.isEmpty()) form.button("no own ffmpeg", "Forget my ffmpeg", null, false, null, () -> {
      Replays.engine().settings(Replays.engine().settings().withFfmpegPath(""));
      encoders = null;
      asked = false;
      Replays.engine().ffmpeg().search();
    });
    form.line("extra", "Extra ffmpeg options", join(e.extra), "None", 500, "Added at the end, for those who know them", text -> {
      e.extra = split(text);
      changed();
    });
  }

  private static final Pattern WORD = Pattern.compile("\"([^\"]*)\"|(\\S+)");

  static String[] split(String text) {
    List<String> out = new ArrayList<>();
    for (Matcher m = WORD.matcher(text); m.find(); ) out.add(m.group(1) != null ? m.group(1) : m.group(2));
    return out.toArray(new String[0]);
  }

  private static String join(String[] words) {
    StringBuilder out = new StringBuilder();
    for (String word : words) out.append(out.length() == 0 ? "" : " ").append(word.isEmpty() || word.indexOf(' ') >= 0 ? "\"" + word + "\"" : word);
    return out.toString();
  }

  private void foot(Ui ui, float x, float y, float w, boolean packGone) {
    ui.rect(x, y, w, ui.px, Look.LINE);
    ExportEstimate now = estimate(ui);
    ExportSettings s = settings();
    Project p = desk.now();
    int ticks = p.range == null ? p.duration() : p.range.length();
    // a missing ffmpeg is offered when the button is pressed
    boolean blocked = now.problem != null && now.problem.code != ReplayError.Code.FFMPEG_MISSING;
    String first = s.width + " \u00D7 " + s.height + ", " + Words.number(s.fps(), 2) + " FPS, " + (p.range == null ? T.f("%s long", Words.length(ticks)) : T.f("%s of %s long", Words.length(ticks), Words.length(p.duration())));
    ui.text(ui.trim(first, w - 24, 9.5F), x + 12, y + 13, 9.5F, Look.SOFT);
    String second = blocked ? Words.error(now.problem) + (now.problem.code == ReplayError.Code.DISK_LOW && now.problem.number > 0 ? T.f(", needs %s", Words.bytes(now.problem.number)) : "")
        : (now.maxBytes <= 0 ? "" : T.f("%s to %s", Words.bytes(now.minBytes), Words.bytes(now.maxBytes))) + (now.seconds < 0 ? "" : T.f(", takes %s", Words.about(now.seconds)));
    float t = ui.lit("problem", blocked);
    ui.text(ui.trim(second, w - 24, 9.5F), x + 12, y + 26, 9.5F, Look.mix(Look.MUTED, Look.WARN, t));
    if (packGone) {
      ui.text(ui.trim("A resource pack is missing", w - 24, 9.5F), x + 12, y + 39, 9.5F, Look.WARN);
      y += 13;
    }
    ui.button("export now", "Export video", "film", x + 12, y + 39, w - 24, 25, Ui.PRIMARY, !blocked, export).tip("Export", "Ctrl+E");
  }
}
