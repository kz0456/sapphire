package dev.sui.config;

import dev.sui.hud.AbstractHudModule;
import dev.sui.hud.Anchor;
import dev.sui.hud.HudManager;
import dev.sui.hud.Setting;
import dev.sui.sapphire.Gfx;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import org.lwjgl.input.Keyboard;

/**
 * The initial module, HUD and client settings.
 *
 * <p>Settings saved by the player take precedence.
 */
public final class Defaults {
  private static final boolean ON_189 = "1.8.9".equals(Gfx.VERSION);

  /**
   * The cards enabled in both shipped profiles.
   */
  private static final Set<String> MODULES_ON = Collections.unmodifiableSet(new HashSet<String>(Arrays.asList(
      "FPS", "Toggle sprint", "Zoom", "Potion status", "HitFix", "Scoreboard", "Boss bar",
      "Waypoints", "Team View", "Chat", "Auto Center Inventory",
      "Tab List", "Nametags", "Saturation", "Screenshot Message Enhancer", "Freelook", "Menu Blur",
      "Fullbright", "Raw Input", "Discord Status", "Sapphire Online")));

  /**
   * Whether resource pack features (Video Settings > Quality) are enabled in a fresh game folder.
   */
  public static final boolean PACK_FEATURES_ON = false;

  /**
   * The option for custom items.
   *
   * <p>This is enabled by default. A pack that has them is mostly made of them, and one that has none costs nothing.
   */
  public static final String CUSTOM_ITEMS = "sapphire.customItems";

  /**
   * The option for custom skies.
   *
   * <p>This is enabled by default in 1.7.10, where skies were always shown before the option existed.
   */
  public static final String CUSTOM_SKY = "sapphire.customSky";

  public static boolean packFeatureOn(String property) {
    return PACK_FEATURES_ON || CUSTOM_ITEMS.equals(property) || (!ON_189 && CUSTOM_SKY.equals(property));
  }

  /**
   * Whether Sapphire's optimal video preset (fewer particles, no distance fog, Fast graphics...) is applied once for a
   * new player.
   */
  public static final boolean OPTIMAL_PRESET_AT_FIRST_LAUNCH = false;

  /**
   * The shipped key bindings. {@code options.txt} takes priority over these.
   */
  public static final int ZOOM_KEY = Keyboard.KEY_C, FREELOOK_KEY = Keyboard.KEY_LMENU;

  /**
   * The places of HUD modules, as {module, anchor, offset x, offset y}. Modules which are not listed keep their own.
   */
  private static final Object[][] LAYOUT = {
      {"FPS", Anchor.TOP_LEFT, 0f, 0f},
      {"CPS", Anchor.TOP_LEFT, 0f, 0f},
      {"Toggle sprint", Anchor.TOP_RIGHT, 0f, 0f},
      {"Armour status", Anchor.BOTTOM_RIGHT, 0f, 0f},
      {"Keystrokes", Anchor.TOP_LEFT, 0f, 0f},
      {"Coordinates", Anchor.TOP_LEFT, 0f, 0f},
      {"Potion status", Anchor.CENTER_LEFT, 0f, 0f},
      {"Direction", Anchor.TOP_CENTER, 0f, 0f},
      {"Scoreboard", Anchor.CENTER_RIGHT, 0f, 0f},
      {"Potion counter", Anchor.TOP_CENTER, 0f, 62f},
      {"Ping", Anchor.TOP_LEFT, 0f, 0f},
      {"Combo", Anchor.TOP_RIGHT, 0f, 0f},
      {"Reach", Anchor.TOP_LEFT, 0f, 0f},
      {"Boss bar", Anchor.TOP_CENTER, 0f, 1f},
      {"Cooldowns", Anchor.BOTTOM_CENTER_LEFT, -125f, 0f},
      {"Resource packs", Anchor.TOP_RIGHT, 0f, 0f},
  };

  /**
   * The differences between the defaults of the modules and the built-in profile.
   */
  private static final Object[][] SETTINGS = {
      {"Potion status", "Border color", 0x9F000000},
      {"Armour status", "Background", false},
      {"Armour status", "Border color", 0x9F000000},
      {"Armour status", "Durability", "Remaining"},
      {"Coordinates", "Border color", 0x9F000000},
      {"Coordinates", "Layout", "Vertical"},
      {"Direction", "Border color", 0x9F000000},
      {"Reach", "Box width", 65f},
      {"Scoreboard", "Hide red score numbers", true},
      {"Scoreboard", "Text shadow", true},
      {"Scoreboard", "Background", true},
      {"Scoreboard", "Background color", 0x50000000},
      {"Scoreboard", "Header color", 0x50000000},
      {"Toggle sprint", "Show label", true},
      {"Tab List", "Highlight color", 0xFFFF0000},
      {"Waypoints", "Text shadow", false},
      {"Waypoints", "Create a waypoint on death", false},
      {"Menu Blur", "Blur strength", 2f},
      {"Discord Status", "Show server", true},
      {"Motion Blur", "Smooth swings", false},
      {"Motion Blur", "Smooth FOV", false},
      {"Motion Blur", "Smooth hand sway", false},
  };

  static final int MENU_FPS = FpsContexts.REFRESH, CHUNK_PACE = 2, PRELOADED_CHUNKS = 8;
  public static final boolean HIDE_ACHIEVEMENTS = true;
  static final boolean HIDE_ARROWS = true, FEWER_AMBIENT_EFFECTS = true, PARTICLE_COLLISIONS = true, HIGH_PRIORITY = false;

  /**
   * The effects that are switched off by default, as {@code AnimationOptions} keys.
   */
  private static final Set<String> ANIMATIONS_OFF = Collections.unmodifiableSet(new HashSet<String>(Arrays.asList(
      "terrain_fog", "fluid_fog")));

  static final int UNFOCUSED_FPS = 30;
  static final int HUD_REFRESH = 20;
  static final int TILE_DISTANCE = 48;
  static final int LAYER_DISTANCE = 128;
  static final int ITEM_DISTANCE = 64;
  static final int ENTITY_DISTANCE = 48;
  static final int NAMETAG_DISTANCE = 64;
  static final int GLINT_DISTANCE = 64;

  private Defaults() {}

  /**
   * Returns whether a module is enabled by default.
   */
  public static boolean moduleOn(String name, boolean previousDefault) {
    return MODULES_ON.contains(name) || ON_189 && "Old Animations".equals(name);
  }

  static boolean animationOn(String key) {
    return !ANIMATIONS_OFF.contains(key);
  }

  /**
   * Applies the profile's places, setting values and client-wide options to freshly built modules.
   *
   * <p>Called once, before the saved config is read, so everything saved replaces it.
   */
  public static void apply(HudManager hud) {
    for (Object[] place : LAYOUT) {
      AbstractHudModule module = hud.find((String) place[0]);
      if (module != null) module.defaultLayout((Anchor) place[1], (Float) place[2], (Float) place[3]);
    }
    for (Object[] row : SETTINGS) {
      AbstractHudModule module = hud.find((String) row[0]);
      if (module == null) continue;
      boolean found = false;
      // a module can have two settings of one name (its own and the shared box setting). both follow the profile.
      for (Setting<?> setting : module.settings()) if (setting.name().equals(row[1]) && set(setting, row[2])) found = true;
      if (!found) System.err.println("[SUI] Default profile: no setting '" + row[1] + "' on " + row[0]);
    }
    GlobalOptions.borderless = false;
    GlobalOptions.chunkPace = CHUNK_PACE;
    GlobalOptions.preloadedChunks = PRELOADED_CHUNKS;
    GlobalOptions.menuFps = MENU_FPS;
    GlobalOptions.particleCollisions = PARTICLE_COLLISIONS;
    GlobalOptions.fewerAmbientEffects = FEWER_AMBIENT_EFFECTS;
    GlobalOptions.highPriority = HIGH_PRIORITY;
    GlobalOptions.hideAchievements = HIDE_ACHIEVEMENTS;
    GlobalOptions.hideStuckArrows = HIDE_ARROWS;
    GlobalOptions.hideGroundArrows = HIDE_ARROWS;
    GlobalOptions.hideFlyingArrows = HIDE_ARROWS;
    GlobalOptions.disabledAnimations.addAll(ANIMATIONS_OFF);
    GlobalOptions.entityDistance = ENTITY_DISTANCE;
    GlobalOptions.tileDistance = TILE_DISTANCE;
    GlobalOptions.hudRefresh = HUD_REFRESH;
  }

  @SuppressWarnings({"rawtypes", "unchecked"})
  private static boolean set(Setting setting, Object value) {
    if (setting instanceof Setting.Toggle && value instanceof Boolean) setting.makeDefault(value);
    else if (setting instanceof Setting.Slider && value instanceof Number) setting.makeDefault(((Number) value).floatValue());
    else if (setting instanceof Setting.Color && value instanceof Number) setting.makeDefault(((Number) value).intValue());
    else if (setting instanceof Setting.Choice && ((Setting.Choice) setting).choices().contains(value)) setting.makeDefault(value);
    else if (setting instanceof Setting.Text && value instanceof String) setting.makeDefault(value);
    else return false;
    return true;
  }
}
