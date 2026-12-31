package dev.replay.ui;

import dev.sapphire.replay.ReplayMods;
import dev.sapphire.text.T;
import dev.replay.api.Clip;
import dev.replay.api.EncoderInfo;
import dev.replay.api.EngineSettings;
import dev.replay.api.ExportEstimate;
import dev.replay.api.ExportSettings;
import dev.replay.api.ExportSettings.Codec;
import dev.replay.api.ExportSettings.Colour;
import dev.replay.api.ExportSettings.Container;
import dev.replay.api.FfmpegSetup;
import dev.replay.api.Project;
import dev.replay.api.ReplayError;
import dev.replay.api.Replays;
import dev.replay.api.SourceDetails;
import dev.replay.ui.kit.Look;
import dev.replay.ui.kit.Menu;
import dev.replay.ui.kit.Ui;
import dev.sui.feature.colorgrading.ColorGradingModule;
import dev.sui.gui.SapphireSheet;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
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
  private static final long[] TARGETS = {0, 20_000_000L, 50_000_000L, 100_000_000L, 1_000_000_000L};
  private static final String[] TARGET_NAMES = {"Best quality", "20 MB, Discord", "50 MB, Nitro Basic", "100 MB, boosted server", "1 GB, Nitro"};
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

  private final EditorScreen screen;
  private final Desk desk;
  private final Form form = new Form();
  private List<EncoderInfo> encoders;
  private boolean asked;
  private ExportEstimate estimate;
  private Project estimatedFor;
  private ExportSettings estimatedWith;
  private long estimatedAt;

  ExportPanel(EditorScreen screen, Desk desk) {
    this.screen = screen;
    this.desk = desk;
  }

  private float original() {
    for (Clip clip : desk.now().clips) {
      SourceDetails details = Sources.details(clip.source);
      if (details != null && details.recordedHeight > 0) return details.recordedWidth / (float) details.recordedHeight;
    }
    return Picture.window();
  }

  /**
   * Returns the width of the video divided by its height.
   */
  float shape() {
    int i = Arrays.asList(SHAPES).indexOf(Prefs.data.export.shape);
    return i < 0 || i == 4 ? original() : SHAPE[i];
  }

  private void size(String shape, int edge) {
    Prefs.Export e = Prefs.data.export;
    e.shape = shape;
    float ratio = shape();
    e.width = Math.round((ratio >= 1 ? edge * ratio : edge) / 2) * 2;
    e.height = Math.round((ratio >= 1 ? edge : edge / ratio) / 2) * 2;
  }

  ExportSettings settings() {
    Prefs.Export e = Prefs.data.export;
    if (e.shape.equals("ORIGINAL")) size(e.shape, Math.min(e.width, e.height));
    return Prefs.export();
  }

  void changed() {
    Prefs.save();
    shown();
  }

  /**
   * Update the preview, which also happens while a slider moves.
   */
  private void shown() {
    if (desk.session == null) return;
    desk.session.view(Prefs.view());
    desk.session.style(settings());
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
    if (!codec.canTargetSize()) e.target = 0;
    java.util.Set<Colour> can = java.util.EnumSet.noneOf(Colour.class);
    if (with != null) can.addAll(with.colours);
    else if (encoders != null) for (EncoderInfo one : encoders) if (one.works && one.codec == codec) can.addAll(one.colours);
    if (!can.isEmpty() && !can.contains(Colour.valueOf(e.colour))) e.colour = can.iterator().next().name();
    changed();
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
    encoders();
    Prefs.Export e = Prefs.data.export;
    ui.text("§lExport", x + 12, y + 17, 11, Look.TEXT);
    ui.iconButton("export panel x", "x", x + w - 28, y + 7, 20, false, true, () -> screen.exportPanel(false)).tip("Close", "Esc");
    ui.rect(x, y + 33, w, ui.px, Look.LINE);
    boolean gone = PackNames.anyMissing(desk.now());
    float foot = gone ? 87 : 74;
    form.begin(ui, x, y + 34, w, h - 34 - foot);
    int edge = Math.min(e.width, e.height);
    form.choice("shape", "Shape", SHAPE_NAMES, Arrays.asList(SHAPES).indexOf(e.shape), "Wide, tall, square, classic or as recorded", i -> {
      size(SHAPES[i], edge);
      changed();
    });
    form.choice("size", "Size", new String[] {"720p", "1080p", "1440p", "4K"}, index(EDGES, edge), "The short side of the video", i -> {
      size(e.shape, EDGES[i]);
      changed();
    });
    form.number("fps", T.in("clips", "Frame rate"), (double) e.fpsNum / e.fpsDen, 3, 1, form.x, form.w, (v, done) -> {
      ExportSettings s = Prefs.export().withFps(Math.abs(v - Math.rint(v)) < 0.001 ? (int) Math.rint(v) : (int) Math.round(v * 1001), Math.abs(v - Math.rint(v)) < 0.001 ? 1 : 1001);
      e.fpsNum = s.fpsNum;
      e.fpsDen = s.fpsDen;
      changed();
    });
    form.row(24);
    form.choice("fps chips", null, new String[] {"30", "60", "120", "240"}, e.fpsDen == 1 ? index(FPS, e.fpsNum) : -1, null, i -> {
      e.fpsNum = FPS[i];
      e.fpsDen = 1;
      changed();
    });
    if ((double) e.fpsNum / e.fpsDen > 120) form.note("Most players show 60. More makes the file larger.");
    Codec codec = Codec.valueOf(e.codec);
    int target = index(TARGETS, e.target);
    form.picker("target", "File size", target < 0 ? Words.bytes(e.target) : TARGET_NAMES[target], "The video is made to fit", (left, top, bottom, width) -> {
      Menu menu = new Menu(screen).least(width);
      for (int i = 0; i < TARGETS.length; i++) {
        long bytes = TARGETS[i];
        if (bytes == 0 || codec.canTargetSize()) menu.pick(TARGET_NAMES[i], e.target == bytes, () -> {
          e.target = bytes;
          changed();
        });
      }
      screen.open(menu.under(left, top, bottom));
    });
    form.picker("folder", "Save videos in", T.raw(Words.folder(Replays.engine().exporter().folder())), "Where videos are saved",
        (left, top, bottom, width) -> screen.open(Exporting.folderMenu(screen).least(width).under(left, top, bottom)));
    form.toggle("motion blur", "Motion blur", e.blur, "Blends several frames into one. Takes longer", () -> {
      e.blur = !e.blur;
      changed();
    });
    if (e.blur) {
      form.choice("blur kind", null, new String[] {"Camera", "Phosphor", "Unity", "Resample"}, e.resample ? 3 : e.unity ? 2 : e.phosphor ? 1 : 0, null, i -> {
        e.phosphor = i == 1;
        e.unity = i == 2;
        e.resample = i == 3;
        changed();
      });
      if (e.phosphor) form.slider("phosphor", T.in("clips", "Strength"), String.valueOf(e.glow), (e.glow - 1) / 9F, "The trails of Sapphire's Phosphor. 10 is the longest", (f, done) -> {
        e.glow = 1 + Math.round(f * 9);
        slid(done);
      });
      if (e.unity) form.slider("unity", T.in("clips", "Strength"), String.valueOf(e.smear), (e.smear - 1) / 9F, "Smears the world while the camera moves. 10 is the longest", (f, done) -> {
        e.smear = 1 + Math.round(f * 9);
        slid(done);
      });
      if (e.resample) {
        form.choice("resample", "Resample from", new String[] {"240", "480", "960"}, index(RESAMPLE, e.resampleFps), "The FPS before blending. More is smoother and slower", i -> {
          e.resampleFps = RESAMPLE[i];
          changed();
        });
        if (Prefs.export().drawn() == 1) form.note("Nothing to blend. Pick a lower frame rate for the video.");
      }
      form.gap(4);
    }
    boolean graded = Prefs.graded();
    form.toggle("grade", "Color Grading", graded, "The colors of a look over the whole video", () -> {
      Prefs.graded(!graded);
      changed();
    });
    if (graded) {
      form.picker("grade look", "Look", look(e.look), null, (left, top, bottom, width) -> {
        Menu menu = new Menu(screen).least(width);
        for (int i = 0; i < ColorGradingModule.LOOKS.length; i++) {
          // the first one changes nothing and stands for the player's own sliders
          String name = i == 0 ? "" : (String) ColorGradingModule.LOOKS[i][0];
          menu.pick(look(name), e.look.equals(name), () -> {
            e.look = name;
            changed();
          });
        }
        screen.open(menu.under(left, top, bottom));
      });
      form.gap(4);
    }
    form.toggle("sound", "Sound", e.sound, null, () -> {
      e.sound = !e.sound;
      changed();
    });
    view(0);
    view(11);
    form.fold("more", "More options", e.more, () -> {
      e.more = !e.more;
      changed();
    });
    if (e.more) more(e, codec);
    form.end();
    foot(ui, x, y + h - foot, w, gone);
  }

  private static String look(String name) {
    return name.isEmpty() ? T.t("My colors") : T.in("look", name);
  }

  private void view(int i) {
    boolean[] view = Prefs.data.export.view;
    form.toggle(Ui.key("view", i), SHOWN[i], view[i], i == 0 ? "Hearts, hotbar, chat and everything else on the screen" : null, () -> {
      view[i] = !view[i];
      changed();
    });
  }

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
   * Add the list of what is in the picture, apart from the HUD and the hand, which have their own switches.
   */
  private void parts(Prefs.Export e) {
    int out = 0;
    for (int i : PARTS) if (!e.view[i]) out++;
    form.picker("parts", "What is shown", hidden(out), null, (left, top, bottom, width) -> {
      Menu menu = new Menu(screen).least(width);
      for (int i : PARTS) menu.tick(SHOWN[i], () -> e.view[i], () -> e.view[0] || !partOfHud(i), () -> {
        e.view[i] = !e.view[i];
        changed();
      });
      screen.open(menu.under(left, top, bottom));
    });
  }

  /**
   * Add the list of the mods the replay shows, as long as leaving them out has an effect.
   */
  private void mods(Prefs.Export e) {
    List<String> names = new ArrayList<>();
    for (Map.Entry<String, Boolean> mod : ReplayMods.there().entrySet())
      // the scoreboard and boss bar are among the parts, and the notice that Clips records is in no replay
      if ((mod.getValue() || e.view[0] && e.view[1]) && !Arrays.asList(SHOWN).contains(mod.getKey()) && !mod.getKey().equals("Clips"))
        names.add(mod.getKey());
    if (names.isEmpty()) return;
    names.sort(Comparator.comparing(SapphireSheet::shown, T.order()));
    int out = 0;
    for (String name : names) if (e.hiddenMods.contains(name)) out++;
    form.picker("mods", "Mods", hidden(out), null, (left, top, bottom, width) -> {
      Menu menu = new Menu(screen).least(width);
      for (String name : names) menu.tick(SapphireSheet.shown(name), () -> !e.hiddenMods.contains(name), () -> true, () -> {
        if (!e.hiddenMods.remove(name)) e.hiddenMods.add(name);
        changed();
      });
      screen.open(menu.under(left, top, bottom));
    });
  }

  private void more(Prefs.Export e, Codec codec) {
    form.gap(4);
    parts(e);
    mods(e);
    form.head("Picture");
    form.toggle("own fov", "My field of view", e.ownFov, "Instead of the recorded one", () -> {
      e.ownFov = !e.ownFov;
      changed();
    });
    view(14);
    form.toggle("scale gui", "Scale the HUD with the size", e.scaleGui, "Off: as small as it was on the recorded screen", () -> {
      e.scaleGui = !e.scaleGui;
      changed();
    });
    form.toggle("supersample", "Draw at twice the size", e.supersample, "Smoother edges. Takes much longer", () -> {
      e.supersample = !e.supersample;
      changed();
    });
    if (e.blur && !e.phosphor && !e.unity && !e.resample) {
      form.head("Motion blur");
      form.slider("samples", "Frames per picture", String.valueOf(e.blurSamples), (e.blurSamples - 2) / 62F, "More is smoother and slower", (f, done) -> {
        e.blurSamples = 2 + Math.round(f * 62);
        slid(done);
      });
      form.slider("shutter", "Shutter", e.shutter + "\u00B0", (e.shutter - 15) / 345F, "How long the blur is. 180\u00B0 looks like film", (f, done) -> {
        e.shutter = 15 + Math.round(f * 69) * 5;
        slid(done);
      });
      form.gap(6);
    }
    form.head("File");
    form.picker("codec", "Format", CODECS[codec.ordinal()], "H.264 plays everywhere", (left, top, bottom, width) -> {
      Menu menu = new Menu(screen).least(width);
      for (Codec one : Codec.values()) menu.pick(CODECS[one.ordinal()], one == codec, () -> codec(one, null));
      screen.open(menu.under(left, top, bottom));
    });
    form.picker("encoder", "Encoder", e.pick ? "Automatic" : e.encoder, "Automatic takes the graphics card when it can", (left, top, bottom, width) -> {
      Menu menu = new Menu(screen).least(width);
      menu.pick("Automatic", e.pick, () -> codec(codec, null));
      if (encoders != null) for (EncoderInfo one : encoders) if (one.works) menu.pick(one.name + (one.hardware ? "  (GPU)" : ""), !e.pick && one.name.equals(e.encoder), () -> codec(one.codec, one));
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
    EncoderInfo with = e.pick ? null : encoder(e.encoder);
    form.picker("colour format", "Color", COLOURS[Colour.valueOf(e.colour).ordinal()], "4:2:0 plays everywhere", (left, top, bottom, width) -> {
      Menu menu = new Menu(screen).least(width);
      for (Colour one : Colour.values()) menu.item(COLOURS[one.ordinal()], one.name().equals(e.colour) ? "check" : null, null, with == null || with.colours.contains(one), () -> {
        e.colour = one.name();
        changed();
      });
      screen.open(menu.under(left, top, bottom));
    });
    if (e.target == 0) {
      form.choice("quality", "Quality", new String[] {"Small", "Good", T.in("clips", "High"), "Master"}, e.customQuality >= 0 ? -1 : ExportSettings.Quality.valueOf(e.quality).ordinal(), null, i -> {
        e.quality = ExportSettings.Quality.values()[i].name();
        e.customQuality = -1;
        changed();
      });
      form.slider("custom quality", "Own value", e.customQuality < 0 ? T.t("Off") : String.valueOf(e.customQuality), Math.max(0, e.customQuality) / 63F,
          "0 to 63, lower is better and larger", (f, done) -> {
            e.customQuality = Math.round(f * 63);
            if (done) changed();
          });
      form.gap(6);
    }
    form.slider("keyframes", "Keyframe every", T.f("%ss", T.number(Words.number(e.keyframes, 1))), (float) (Math.log(e.keyframes / 0.1) / Math.log(600)), "Shorter is easier to edit and larger", (f, done) -> {
      double v = 0.1 * Math.pow(600, f);
      e.keyframes = (float) (v < 2 ? Math.round(v * 10) / 10.0 : Math.round(v));
      if (done) changed();
    });
    if (e.sound) form.slider("audio", "Sound quality", e.audioKbps + " kbit/s", (e.audioKbps - 64) / 448F, null, (f, done) -> {
      e.audioKbps = 64 + Math.round(f * 14) * 32;
      if (done) changed();
    });
    form.gap(4);
    form.toggle("show preview", "Preview while exporting", e.preview, null, () -> {
      e.preview = !e.preview;
      changed();
    });
    form.head("ffmpeg");
    EngineSettings s = Replays.engine().settings();
    form.ui.button("own ffmpeg", "Own ffmpeg", null, form.x, form.y, form.w, 20, Ui.RAISED, true, () -> screen.exporting().choose(() -> {
      encoders = null;
      asked = false;
      screen.say("This ffmpeg works");
    })).tip("Use an ffmpeg from your PC");
    form.row(28);
    FfmpegSetup ffmpeg = Replays.engine().ffmpeg();
    form.note(ffmpeg.state() == FfmpegSetup.State.FOUND ? T.f("ffmpeg %s is ready.", ffmpeg.version()) : "ffmpeg is asked for at the first export.");
    if (!s.ffmpegPath.isEmpty()) {
      form.ui.button("no own ffmpeg", "Forget my ffmpeg", null, form.x, form.y, form.w, 20, Ui.RAISED, true, () -> {
        Replays.engine().settings(Replays.engine().settings().withFfmpegPath(""));
        encoders = null;
        asked = false;
        Replays.engine().ffmpeg().search();
      });
      form.row(26);
    }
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
    String first = s.width + " \u00D7 " + s.height + ", " + (p.range == null ? T.f("%s long", Words.length(ticks)) : T.f("%s of %s long", Words.length(ticks), Words.length(p.duration())));
    ui.text(ui.trim(first, w - 24, 9.5F), x + 12, y + 13, 9.5F, Look.SOFT);
    String second = blocked ? Words.error(now.problem) + (now.problem.code == ReplayError.Code.DISK_LOW && now.problem.number > 0 ? T.f(", needs %s", Words.bytes(now.problem.number)) : "")
        : (now.maxBytes <= 0 ? "" : T.f("%s to %s", Words.bytes(now.minBytes), Words.bytes(now.maxBytes))) + (now.seconds < 0 ? "" : T.f(", takes %s", Words.about(now.seconds)));
    float t = ui.lit("problem", blocked);
    ui.text(ui.trim(second, w - 24, 9.5F), x + 12, y + 26, 9.5F, Look.mix(Look.MUTED, Look.WARN, t));
    if (packGone) {
      ui.text(ui.trim("A resource pack is missing", w - 24, 9.5F), x + 12, y + 39, 9.5F, Look.WARN);
      y += 13;
    }
    ui.button("export now", "Export video", "film", x + 12, y + 39, w - 24, 25, Ui.PRIMARY, !blocked, screen::export).tip("Export", "Ctrl+E");
  }
}
