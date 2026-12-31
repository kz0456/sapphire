package dev.replay.ui;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.replay.api.ExportSettings;
import dev.replay.api.Grade;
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
    boolean pick = true, blur, phosphor, unity, resample, sound = true, preview = true, scaleGui = true, more, supersample, ownFov;
    int customQuality = -1, blurSamples = 8, shutter = 180, glow = 5, smear = 3, resampleFps = 960, audioKbps = 256;

    /**
     * Whether to apply Color Grading, or null to follow the mod.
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
  }

  private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
  static Data data = new Data();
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
      if (read.export.extra == null) read.export.extra = new String[0];
      Export e = read.export, fresh = new Export();
      e.shape = known(new String[] {"WIDE", "TALL", "SQUARE", "CLASSIC", "ORIGINAL"}, e.shape, fresh.shape);
      e.container = of(ExportSettings.Container.class, e.container, ExportSettings.Container.MP4).name();
      e.codec = of(ExportSettings.Codec.class, e.codec, ExportSettings.Codec.H264).name();
      e.quality = of(ExportSettings.Quality.class, e.quality, ExportSettings.Quality.HIGH).name();
      e.colour = of(ExportSettings.Colour.class, e.colour, ExportSettings.Colour.YUV420).name();
      if (Arrays.binarySearch(ExportPanel.RESAMPLE, e.resampleFps) < 0) e.resampleFps = fresh.resampleFps;
      if (e.encoder == null) e.encoder = "";
      if (e.look == null || look(e.look) < 0) e.look = "";
      if (read.sort == null) read.sort = "NEW";
      data = read;
    } catch (IOException | RuntimeException e) {
      EngineImpl.LOG.warn("The Clips screens start with their defaults", e);
    }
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

  static ViewOptions view() {
    boolean[] v = data.export.view;
    return new ViewOptions(v[0], v[1], v[2], v[3], v[4], v[5], v[6], v[7], v[8], v[9], v[10], v[11], v[12], v[13], v[14],
        data.export.ownFov ? ViewOptions.Fov.VIEWER : ViewOptions.Fov.RECORDED, 0, data.export.hiddenMods);
  }

  /**
   * Whether the video gets the colors of a look.
   */
  static boolean graded() {
    ColorGradingModule mod = Features.get(ColorGradingModule.class);
    return data.export.grade != null ? data.export.grade : mod != null && mod.enabled();
  }

  static void graded(boolean on) {
    ColorGradingModule mod = Features.get(ColorGradingModule.class);
    data.export.grade = on;
    // sliders that were never moved have no visible effect
    if (on && data.export.look.isEmpty() && (mod == null || grade(mod.values()).neutral())) data.export.look = "Vivid";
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
    if (!graded()) return null;
    int look = look(data.export.look);
    ColorGradingModule mod = Features.get(ColorGradingModule.class);
    return look >= 0 ? grade(ColorGradingModule.look(look)) : mod == null ? null : grade(mod.values());
  }

  private static String known(String[] all, String value, String otherwise) {
    return Arrays.asList(all).contains(value) ? value : otherwise;
  }

  private static <E extends Enum<E>> E of(Class<E> type, String name, E otherwise) {
    for (E one : type.getEnumConstants()) if (one.name().equals(name)) return one;
    return otherwise;
  }

  static ExportSettings export() {
    Export e = data.export;
    return new ExportSettings(e.width, e.height, e.fpsNum, e.fpsDen, of(ExportSettings.Container.class, e.container, null),
        of(ExportSettings.Codec.class, e.codec, null), e.pick ? "" : e.encoder, of(ExportSettings.Quality.class, e.quality, null),
        e.customQuality, e.target, of(ExportSettings.Colour.class, e.colour, null), e.keyframes, e.blur, e.blurSamples, e.shutter,
        e.phosphor ? Math.max(1, e.glow) : 0, e.unity ? Math.max(1, e.smear) : 0, e.resample ? e.resampleFps : 0, grade(), e.supersample, e.sound, e.audioKbps, e.preview, e.scaleGui, view(), null, Arrays.asList(e.extra));
  }
}
