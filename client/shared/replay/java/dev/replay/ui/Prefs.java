package dev.replay.ui;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.replay.api.ExportSettings;
import dev.replay.api.Grade;
import dev.replay.api.Project;
import dev.replay.api.Spot;
import dev.replay.api.Style;
import dev.replay.api.ViewOptions;
import dev.replay.engine.EngineContext;
import dev.replay.engine.EngineImpl;
import dev.sui.feature.Features;
import dev.sui.feature.colorgrading.ColorGradingModule;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * How the player left the screens, stored in screens.json.
 *
 * <p>Must be used from the client thread, except for writing.
 */
public final class Prefs {
  /**
   * The content of the file.
   *
   * <p>Only plain values are used, so that a damaged or older file can still be read.
   */
  static final class Data {
    boolean list, shelf, inspector = true, snap = true, guides, muted, loop;
    String sort = "NEW";
    float shelfWidth = 176, sideWidth = 206, timelineHeight = 158;

    /**
     * Whether a clip was saved that the player has not seen in the library.
     */
    boolean unseen;
    float flySpeed = 0.05F;
    Export export = new Export();
  }

  /**
   * The export settings without the file.
   */
  static final class Export {
    String shape = "WIDE";
    int width = 1920, height = 1080, fpsNum = 60, fpsDen = 1;
    String container = "MP4", codec = "H264", encoder = "", quality = "HIGH", colour = "YUV420";
    boolean pick = true, blur, phosphor, unity, resample, sound = true, preview = true, scaleGui = true, supersample, ownFov;
    int customQuality = -1, blurSamples = 8, shutter = 180, glow = 5, smear = 3, resampleFps = 960, audioKbps = 256;

    /**
     * Whether to resample, or null for a file from when this was a kind of motion blur.
     */
    Boolean resampling;

    /**
     * Whether torches light up what is near them, or null to go by the Lighting mod.
     */
    Boolean lights;

    /**
     * What decides the size of the file, which is QUALITY, SIZE or CUSTOM, or null for an older file.
     */
    String mode;
    String rate = "CQP";
    int kbps = 50_000, peakKbps = 75_000;

    /**
     * The colors of the last project that changed them, or null to go by {@link #grade} and {@link #look}.
     */
    int[] colors;

    /**
     * Whether to apply Color Grading, or null to follow the mod. Only read from older files.
     */
    Boolean grade;

    /**
     * One of the mod's looks, or an empty string for its own sliders.
     */
    String look = "";
    long target;
    float keyframes = 2;
    boolean[] view = {true, true, true, true, true, true, true, true, true, true, true, true, true, true, false};
    String[] extra = {};

    /**
     * The names of mods that are left out of the picture.
     */
    java.util.Set<String> hiddenMods = new java.util.TreeSet<>();
    java.util.Set<String> addedMods = new java.util.TreeSet<>();

    /**
     * Where boxes of the HUD are, as their anchor, offset and scale.
     */
    java.util.Map<String, float[]> spots = new java.util.TreeMap<>();

    /**
     * The parts of the export panel that are open.
     */
    java.util.Set<String> open = new java.util.TreeSet<>(java.util.Collections.singleton("resample"));

    boolean resamples() {
      return resampling && (double) resampleFps > (double) fpsNum / fpsDen;
    }
  }

  static final String[] RATES = {"CQP", "VBR", "CBR", "LOSSLESS"};
  private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
  static Data data = new Data();

  static {
    update(data.export);
  }

  private static EngineContext context;
  private static boolean loaded, queued;

  private Prefs() {}

  static void use(EngineContext engine) {
    context = engine;
  }

  private static Path file() {
    return new File(context.folder(), "screens.json").toPath();
  }

  /**
   * Read the file.
   *
   * <p>This happens when a screen opens for the first time rather than while the game starts.
   */
  static void load() {
    if (loaded) return;
    loaded = true;
    try {
      if (!Files.isRegularFile(file())) return;
      Data read = GSON.fromJson(new String(Files.readAllBytes(file()), StandardCharsets.UTF_8), Data.class);
      if (read == null) return;
      if (read.export == null) read.export = new Export();
      if (read.export.view == null || read.export.view.length != 15) read.export.view = new Export().view;
      if (read.export.hiddenMods == null) read.export.hiddenMods = new java.util.TreeSet<>();
      if (read.export.addedMods == null) read.export.addedMods = new java.util.TreeSet<>();
      if (read.export.spots == null) read.export.spots = new java.util.TreeMap<>();
      if (read.export.open == null) read.export.open = new java.util.TreeSet<>();
      read.export.spots.values().removeIf(at -> at == null || at.length != 4);
      if (read.export.colors != null && read.export.colors.length != 6) read.export.colors = null;
      if (read.export.extra == null) read.export.extra = new String[0];
      Export e = read.export, fresh = new Export();
      e.shape = known(new String[] {"WIDE", "TALL", "SQUARE", "CLASSIC", "ORIGINAL"}, e.shape, fresh.shape);
      e.container = of(ExportSettings.Container.class, e.container, ExportSettings.Container.MP4).name();
      e.codec = of(ExportSettings.Codec.class, e.codec, ExportSettings.Codec.H264).name();
      e.quality = of(ExportSettings.Quality.class, e.quality, ExportSettings.Quality.HIGH).name();
      e.colour = of(ExportSettings.Colour.class, e.colour, ExportSettings.Colour.YUV420).name();
      if (Arrays.binarySearch(ExportPanel.RESAMPLE, e.resampleFps) < 0) e.resampleFps = fresh.resampleFps;
      if (e.encoder == null) e.encoder = "";
      e.rate = known(RATES, e.rate, fresh.rate);
      update(e);
      if (e.look == null || look(e.look) < 0) e.look = "";
      if (read.sort == null) read.sort = "NEW";
      data = read;
    } catch (IOException | RuntimeException e) {
      EngineImpl.LOG.warn("The Clips screens start with their defaults", e);
    }
  }

  /**
   * Carry over what an older file says in another way.
   */
  private static void update(Export e) {
    if (e.resampling == null) {
      e.resampling = e.blur && e.resample;
      if (e.resampling) e.blur = false;
    }
    if (!Arrays.asList("QUALITY", "SIZE", "CUSTOM").contains(e.mode)) e.mode = e.target > 0 ? "SIZE" : e.customQuality >= 0 ? "CUSTOM" : "QUALITY";
    if (e.customQuality < 0) e.customQuality = 18;
    if (e.target <= 0) e.target = 50_000_000L;
  }

  /**
   * Write the file once, shortly after this and off the client thread.
   */
  static void save() {
    if (queued) return;
    queued = true;
    context.post(() -> {
      queued = false;
      String text = GSON.toJson(data);
      context.files().execute(() -> {
        try {
          Files.createDirectories(file().getParent());
          Path next = file().resolveSibling("screens.json.tmp");
          Files.write(next, text.getBytes(StandardCharsets.UTF_8));
          Files.move(next, file(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
          EngineImpl.LOG.warn("The state of the Clips screens was not saved", e);
        }
      });
    });
  }

  /**
   * Returns the look of a project that has none of its own, which is the last one the player made.
   */
  static Style style() {
    return new Style(grade(), view());
  }

  static Style style(Project project) {
    return project.style == null ? style() : project.style;
  }

  private static ViewOptions view() {
    Export e = data.export;
    Map<String, Spot> spots = new HashMap<>();
    for (Map.Entry<String, float[]> one : e.spots.entrySet()) {
      float[] at = one.getValue();
      spots.put(one.getKey(), new Spot((int) at[0], at[1], at[2], at[3]));
    }
    return with(new ViewOptions(true, true, true, true, true, true, true, true, true, true, true, true, true, true, false,
        e.ownFov ? ViewOptions.Fov.VIEWER : ViewOptions.Fov.RECORDED, 0, e.hiddenMods, e.addedMods, spots, e.lights), e.view);
  }

  /**
   * Returns what the picture shows, in the order of {@link ViewOptions}.
   */
  static boolean[] parts(ViewOptions v) {
    return new boolean[] {v.hud, v.sapphireHud, v.chat, v.scoreboard, v.bossBar, v.titles, v.actionBar, v.hotbar, v.crosshair, v.nameTags,
        v.particles, v.hand, v.screens, v.cursor, v.hudInFreeCamera};
  }

  static ViewOptions with(ViewOptions from, boolean[] v) {
    return new ViewOptions(v[0], v[1], v[2], v[3], v[4], v[5], v[6], v[7], v[8], v[9], v[10], v[11], v[12], v[13], v[14], from.fov, from.guiScale,
        from.hiddenMods, from.addedMods, from.spots, from.lights);
  }

  /**
   * Keep what the player changed in a project for the next one.
   */
  static void remember(Style before, Style now) {
    Export e = data.export;
    if (!Objects.equals(before.grade, now.grade)) e.colors = now.grade == null ? ColorGradingModule.look(0) : now.grade.sliders();
    if (!before.view.equals(now.view)) {
      e.view = parts(now.view);
      e.ownFov = now.view.fov == ViewOptions.Fov.VIEWER;
      e.lights = now.view.lights;
      e.hiddenMods = new java.util.TreeSet<>(now.view.hiddenMods);
      e.addedMods = new java.util.TreeSet<>(now.view.addedMods);
      e.spots = new java.util.TreeMap<>();
      for (Map.Entry<String, Spot> one : now.view.spots.entrySet()) {
        Spot at = one.getValue();
        e.spots.put(one.getKey(), new float[] {at.anchor, at.x, at.y, at.scale});
      }
    }
    save();
  }

  /**
   * Returns the colors with what the Color Grading mod leaves alone, or null if they change nothing.
   */
  static Grade shown(Grade grade) {
    return grade == null || grade.neutral() ? null : grade(grade.sliders());
  }

  static int look(String name) {
    for (int i = 0; i < ColorGradingModule.LOOKS.length; i++) if (ColorGradingModule.LOOKS[i][0].equals(name)) return i;
    return -1;
  }

  /**
   * Returns the colors the mod currently gives to the game, or null for none.
   */
  static Grade live() {
    ColorGradingModule mod = Features.get(ColorGradingModule.class);
    return mod == null || !mod.enabled() ? null : grade(mod.values());
  }

  private static Grade grade(int[] v) {
    ColorGradingModule mod = Features.get(ColorGradingModule.class);
    return new Grade(v[0], v[1], v[2], v[3], v[4], v[5], mod != null && mod.nametags.get(), mod != null && mod.hurt.get());
  }

  private static Grade grade() {
    Export e = data.export;
    ColorGradingModule mod = Features.get(ColorGradingModule.class);
    int look = look(e.look);
    boolean on = e.grade != null ? e.grade : mod != null && mod.enabled();
    int[] v = e.colors != null ? e.colors : !on ? null : look >= 0 ? ColorGradingModule.look(look) : mod == null ? null : mod.values();
    if (v == null) return null;
    Grade grade = new Grade(v[0], v[1], v[2], v[3], v[4], v[5], false, false);
    return grade.neutral() ? null : grade;
  }

  private static String known(String[] all, String value, String otherwise) {
    return Arrays.asList(all).contains(value) ? value : otherwise;
  }

  private static <E extends Enum<E>> E of(Class<E> type, String name, E otherwise) {
    for (E one : type.getEnumConstants()) if (one.name().equals(name)) return one;
    return otherwise;
  }

  /**
   * Returns the export settings with the look of a project.
   */
  static ExportSettings export(Style style) {
    Export e = data.export;
    boolean resamples = e.resamples();
    // some codecs have neither
    boolean free = of(ExportSettings.Codec.class, e.codec, ExportSettings.Codec.H264).canTargetSize();
    return new ExportSettings(e.width, e.height, e.fpsNum, e.fpsDen, of(ExportSettings.Container.class, e.container, null),
        of(ExportSettings.Codec.class, e.codec, null), e.pick ? "" : e.encoder, of(ExportSettings.Quality.class, e.quality, null),
        e.customQuality, free && e.mode.equals("CUSTOM") ? of(ExportSettings.Rate.class, e.rate, null) : ExportSettings.Rate.QUALITY, e.kbps, e.peakKbps,
        free && e.mode.equals("SIZE") ? e.target : 0, of(ExportSettings.Colour.class, e.colour, null), e.keyframes, e.blur || resamples, e.blurSamples, e.shutter,
        e.phosphor && !resamples ? Math.max(1, e.glow) : 0, e.unity && !resamples ? Math.max(1, e.smear) : 0, resamples ? e.resampleFps : 0,
        shown(style.grade), e.supersample, e.sound, e.audioKbps, e.preview, e.scaleGui, style.view, null, null, Arrays.asList(e.extra));
  }
}
