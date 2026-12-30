package dev.sui.config;

import dev.sui.hud.Setting;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.util.EnumParticleTypes;

/**
 * The picture settings of Video Settings.
 *
 * <p>The group of a row is the page it is shown on.
 */
public final class VideoOptions {
  /**
   * The row names and the system properties read by the renderer at its next resource reload.
   */
  private static final String[][] PACK_FEATURES = {
      {"Random mobs", "sapphire.randomMobs", "Alternate mob skins from the resource pack"},
      {"HD fonts", "sapphire.hdFonts", "High resolution font from the resource pack"},
      {"Custom colours", "sapphire.customColors", "Water, grass, foliage and lightmap colours from the resource pack"},
      {"Connected textures", "sapphire.connectedTextures", "Glass, bookshelves and other blocks join up where the resource pack supports it"},
      {"Custom items", Defaults.CUSTOM_ITEMS, "Items and worn armour change their look where the resource pack supports it"},
      {"Custom sky", "sapphire.customSky", "Skies from the resource pack"},
  };
  private static final String[] ANIMATION_KEYS = {"water_animation", "lava_animation", "fire_animation", "portal_animation",
      "redstone_dust", "void_particles", "item_block_break", "damage_numbers"};

  private VideoOptions() {}

  /**
   * Applies {@link Defaults#packFeatureOn} to the features the player never set.
   *
   * <p>Must be called before resources first load. A property given at launch is left alone.
   */
  public static void packFeatureDefaults() { applyPackSettings(); }

  private static boolean applyPackSettings() {
    boolean changed = false;
    for (int i = 0; i < PACK_FEATURES.length; i++) {
      String key = PACK_FEATURES[i][1];
      if (launchPackValues[i] == null) {
        launchPackValues[i] = System.getProperty(key, Boolean.toString(Defaults.packFeatureOn(key)));
      }
      Boolean saved = GlobalOptions.packFeatures.get(key);
      String next = saved == null ? launchPackValues[i] : saved.toString();
      if (!next.equals(System.getProperty(key))) {
        System.setProperty(key, next);
        changed = true;
      }
    }
    return changed;
  }

  private static final String[] launchPackValues = new String[PACK_FEATURES.length];

  static void profileChanged(com.google.gson.JsonObject old) {
    if (old.get("borderless").getAsBoolean() != GlobalOptions.borderless) Borderless.apply(GlobalOptions.borderless);
    if (old.get("highPriority").getAsBoolean() != GlobalOptions.highPriority)
      dev.sui.render.GamePriority.apply(GlobalOptions.highPriority);
    boolean textures = applyPackSettings();
    applySkySharpness(GlobalOptions.skySharpness);
    boolean terrain = old.get("clearGlass").getAsInt() != GlobalOptions.clearGlass
        || old.get("leavesMode").getAsInt() != GlobalOptions.leavesMode
        || old.get("hideFoliage").getAsBoolean() != GlobalOptions.hideFoliage;
    terrain |= old.get("betterGrass").getAsBoolean() != GlobalOptions.betterGrass;
    if (old.get("anisotropy").getAsInt() != GlobalOptions.anisotropy) {
      applyAnisotropy(GlobalOptions.anisotropy);
      textures = true;
    }
    if (old.get("fxaa").getAsBoolean() != GlobalOptions.fxaa) applyFxaa(GlobalOptions.fxaa);
    if (old.get("vignette").getAsBoolean() != GlobalOptions.vignette) applyVignette(GlobalOptions.vignette);
    Minecraft mc = Minecraft.getMinecraft();
    if (textures) mc.scheduleResourcesRefresh();
    else if (terrain && mc.renderGlobal != null) mc.renderGlobal.loadRenderers();
  }

  /**
   * The values of a new game folder, which the reset arrows of the sliders go back to.
   *
   * <p>Render distance, max FPS, brightness and mipmap levels are the game's own first-run values. Cloud height and the
   * two fog values are the starting values of GlobalOptions.
   */
  static final int FACTORY_RENDER_DISTANCE_64_BIT = 12, FACTORY_RENDER_DISTANCE_32_BIT = 8, FACTORY_MAX_FPS = 120,
      FACTORY_BRIGHTNESS = 0, FACTORY_MIPMAP_LEVELS = 4, FACTORY_CLOUD_HEIGHT = 128, FACTORY_FOG_START = 75, FACTORY_FOG_END = 100;

  /**
   * Returns the game's first-run render distance on this Java, limited to what the slider allows.
   */
  static int factoryRenderDistance(boolean java64Bit, int sliderMax) {
    return Math.min(java64Bit ? FACTORY_RENDER_DISTANCE_64_BIT : FACTORY_RENDER_DISTANCE_32_BIT, sliderMax);
  }
  public static List<Setting<?>> build() {
    Minecraft mc = Minecraft.getMinecraft();
    GameSettings g = mc.gameSettings;
    List<Setting<?>> list = new ArrayList<>();
    add(list, "Main", choice("Graphics", g.fancyGraphics ? 1 : 0, new String[] {"Fast", "Fancy"}, 1, "Fancy adds transparent leaves, entity shadows and the vignette"));
    add(list, "Main", slider("Render distance", g.renderDistanceChunks, factoryRenderDistance(mc.isJava64bit(), 32), 2, 32, 1, "How many chunks you can see. The biggest setting for FPS. Servers can limit it"));
    add(list, "Main", choice("Smooth lighting", g.ambientOcclusion, new String[] {"Off", "Minimum", "Maximum"}, 2, "Soft shadows in block corners. Off is fastest"));
    add(list, "Main", slider("Max FPS", g.limitFramerate, FACTORY_MAX_FPS, FrameRateLimit.MIN, FrameRateLimit.UNLIMITED, FrameRateLimit.STEP, "Frame rate cap from 30 to 2,000 FPS, or unlimited"));
    add(list, "Main", toggle("VSync", g.enableVsync, false, "Matches the monitor refresh rate. Stops tearing but adds input delay"));
    add(list, "Main", toggle("View bobbing", g.viewBobbing, true, "The camera sways as you walk"));
    add(list, "Main", choice("GUI scale", g.guiScale, new String[] {"Auto", "Small", "Normal", "Large"}, 0, "Size of menus and the hotbar"));
    add(list, "Main", choice("HUD scale", GlobalOptions.hudScale, new String[] {"Auto", "Fixed", "GUI scale"}, 0, "Size of the HUD boxes before their own scale. Auto: the same at every GUI scale, doubled above GUI scale 4. Fixed: never doubled. GUI scale: follows GUI scale"));
    add(list, "Main", slider("Brightness", Math.round(g.gammaSetting * 100f), FACTORY_BRIGHTNESS, 0, 100, 5, "Vanilla gamma. The Fullbright mod goes further"));
    add(list, "Main", toggle("Block alternatives", g.allowBlockAlternatives, true, "Random rotated block variants from resource packs"));
    add(list, "Main", dynamicFovRow());

    add(list, "Quality", slider("Mipmap levels", g.mipmapLevels, FACTORY_MIPMAP_LEVELS, 0, 4, 1, "Smooths distant textures. 0 is sharpest and fastest"));
    add(list, "Quality", choice("Anisotropic filtering", Integer.numberOfTrailingZeros(GlobalOptions.anisotropy), new String[] {"Off", "2x", "4x", "8x", "16x"}, 0, "Keeps ground textures sharp at shallow angles. Needs Mipmap levels above 0"));
    add(list, "Quality", toggle("FXAA", GlobalOptions.fxaa, false, "Antialiasing: smooths jagged edges. Costs a little FPS and slightly softens text"));
    add(list, "Quality", choice("Clear glass", GlobalOptions.clearGlass, new String[] {"Off", "Regular", "All"}, 0, "Glass is not drawn, frame included, so you see straight through it. Regular: normal glass and panes. All: stained glass too"));
    add(list, "Quality", toggle("Better grass", GlobalOptions.betterGrass, false, "The sides of grass blocks are fully green, like the top. Same speed"));
    for (String[] feature : PACK_FEATURES) add(list, "Quality", toggle(feature[0], !"false".equals(System.getProperty(feature[1])), Defaults.packFeatureOn(feature[1]), feature[2]));
    add(list, "Quality", slider("Sky sharpness (%)", GlobalOptions.skySharpness, 0, 0, 100, 5, "Sharpens only the custom sky of your resource pack. 0 is the pack's own picture"));

    add(list, "Details", choice("Clouds", g.clouds, new String[] {"Off", "Fast", "Fancy"}, 2, "Off is fastest"));
    add(list, "Details", slider("Cloud height", GlobalOptions.cloudHeight, FACTORY_CLOUD_HEIGHT, 64, 256, 4, "How high the clouds sit. Vanilla is 128"));
    add(list, "Details", choice("Leaves", GlobalOptions.leavesMode, new String[] {"Follow graphics", "Fast", "Fancy"}, 0, "Solid or see-through leaves, separate from Graphics. Fast is much quicker in forests"));
    add(list, "Details", animationRow("rain_snow"));
    add(list, "Details", animationRow("sky_clouds"));
    add(list, "Details", animationRow("stars"));
    add(list, "Details", animationRow("sun_moon"));
    add(list, "Details", animationRow("terrain_fog"));
    add(list, "Details", slider("Fog start", GlobalOptions.fogStart, FACTORY_FOG_START, 0, 100, 5, "How far away distance fog begins, as a percent of your render distance. Vanilla is 75"));
    add(list, "Details", slider("Fog end", GlobalOptions.fogEnd, FACTORY_FOG_END, 25, 200, 5, "Where distance fog becomes solid. Higher pushes it past your render distance. Vanilla is 100"));
    add(list, "Details", animationRow("fluid_fog"));
    add(list, "Details", toggle("Held item names", g.heldItemTooltips, true, "The item name above the hotbar when you switch"));
    add(list, "Details", toggle("Entity shadows", g.entityShadows, true, "The round shadow under players, mobs and items. Off saves a little in crowds"));
    add(list, "Details", toggle("Vignette", GlobalOptions.vignette, true, "The dark edges of the screen on Fancy graphics"));

    for (String key : ANIMATION_KEYS) add(list, "Animations", animationRow(key));
    for (EnumParticleTypes type : EnumParticleTypes.values())
      add(list, "Particle types", toggle(AnimationOptions.readable(type), GlobalOptions.animationEnabled(AnimationOptions.particleKey(type)), true, "Turn off to stop this particle from appearing"));

    add(list, "Other", toggle("Fullscreen", mc.isFullScreen(), false, "Exclusive fullscreen. Borderless is in the General tab of the Sapphire menu"));
    if (Resolution.supported()) {
      String[] sizes = Resolution.choices();
      add(list, "Other", choice("Resolution", Resolution.index(sizes), sizes, 0, "Fullscreen: the monitor switches to this resolution. Borderless: the game is drawn at this resolution and stretched over the screen, so it looks the same. Native is your monitor's own"));
    }
    add(list, "Other", toggle("Advanced tooltips", g.advancedItemTooltips, false, "Item tooltips also show the item id and durability (F3+H)"));
    return list;
  }

  /**
   * Creates the dynamic FOV row.
   *
   * <p>FOV Changer only acts while it is on.
   */
  static Setting.Toggle dynamicFovRow() {
    return toggle("Dynamic FOV", GlobalOptions.dynamicFov, true,
        "The view widens when you sprint, fly or have Speed, and narrows with Slowness or a drawn bow. Off keeps your FOV fixed and overrides FOV Changer");
  }

  /**
   * Applies a row of the animation switches.
   *
   * @return Whether the row is one.
   */
  static boolean applyAnimation(Setting<?> s) {
    String[] keys = AnimationOptions.OTHER_KEYS, names = AnimationOptions.OTHER_NAMES;
    for (int i = 0; i < names.length; i++) {
      if (names[i].equals(s.name())) {
        GlobalOptions.animationEnabled(keys[i], (Boolean) s.get());
        return true;
      }
    }
    return false;
  }

  /**
   * Applies a row that switches a particle type.
   *
   * @return Whether the row is one.
   */
  static boolean applyParticle(Setting<?> s) {
    if (!(s instanceof Setting.Toggle) || !"Particle types".equals(s.group())) return false;
    for (EnumParticleTypes type : EnumParticleTypes.values()) {
      if (AnimationOptions.readable(type).equals(s.name())) {
        GlobalOptions.animationEnabled(AnimationOptions.particleKey(type), (Boolean) s.get());
        return true;
      }
    }
    return false;
  }

  /**
   * Applies a row that is a resource pack feature.
   *
   * <p>It takes effect at the next resource reload, which the caller must schedule.
   *
   * @return Whether the row is one.
   */
  static boolean applyPackFeature(Setting<?> s) {
    for (String[] feature : PACK_FEATURES) {
      if (feature[0].equals(s.name())) {
        boolean on = (Boolean) s.get();
        System.setProperty(feature[1], on ? "true" : "false");
        GlobalOptions.packFeatures.put(feature[1], on);
        return true;
      }
    }
    return false;
  }

  /**
   * Sets the level, which takes effect when the block textures are next built.
   *
   * <p>The caller must schedule that.
   */
  static void applyAnisotropy(int level) {
    GlobalOptions.anisotropy = level;
    System.setProperty("sapphire.anisotropy", Integer.toString(level));
  }

  static void applyFxaa(boolean on) {
    GlobalOptions.fxaa = on;
    System.setProperty("sapphire.fxaa", on ? "true" : "false");
  }

  /**
   * Sets the sky sharpness, which the sky code reads every frame.
   */
  static void applySkySharpness(int percent) {
    GlobalOptions.skySharpness = percent;
    System.setProperty("sapphire.skySharpness", Integer.toString(percent));
  }

  static void applyVignette(boolean on) {
    GlobalOptions.vignette = on;
  }

  /**
   * Applies the settings that are read at resource load, which ran before they were known.
   *
   * <p>Must be called once the game has started.
   */
  public static void startup() {
    // Minecraft compares the live cap to this value before calling Display.sync
    GameSettings.Options.FRAMERATE_LIMIT.setValueMax(FrameRateLimit.UNLIMITED);
    OptimalPreset.firstLaunch();
    holdParticleLevel();
    Migrations.run();
    applySkySharpness(GlobalOptions.skySharpness);
    System.setProperty("sapphire.fxaa", GlobalOptions.fxaa ? "true" : "false");
    boolean anyOff = GlobalOptions.anisotropy > 1;
    if (anyOff) System.setProperty("sapphire.anisotropy", Integer.toString(GlobalOptions.anisotropy));
    for (java.util.Map.Entry<String, Boolean> e : GlobalOptions.packFeatures.entrySet()) {
      System.setProperty(e.getKey(), e.getValue() ? "true" : "false");
      anyOff |= !e.getValue();
    }
    if (anyOff) Minecraft.getMinecraft().scheduleResourcesRefresh();
  }

  /**
   * Holds vanilla's particle level at All.
   *
   * <p>It has no row, as the switches of each type replace it, and Minimal would also hide the crits those switches keep.
   */
  static void holdParticleLevel() {
    GameSettings g = Minecraft.getMinecraft().gameSettings;
    if (g != null && g.particleSetting != 0) {
      g.particleSetting = 0;
      g.saveOptions();
    }
  }

  private static Setting<?> animationRow(String key) {
    String[] keys = AnimationOptions.OTHER_KEYS, names = AnimationOptions.OTHER_NAMES;
    for (int i = 0; i < keys.length; i++) {
      if (keys[i].equals(key)) return toggle(names[i], GlobalOptions.animationEnabled(key), Defaults.animationOn(key), "Turn off to skip this effect");
    }
    throw new IllegalArgumentException(key);
  }

  private static void add(List<Setting<?>> list, String group, Setting<?> s) {
    s.setGroup(group);
    list.add(s);
  }

  /**
   * Creates a slider that shows {@code v} and resets to {@code def}, the value of a new game folder.
   */
  static Setting.Slider slider(String name, float v, float def, float min, float max, float step, String tip) {
    Setting.Slider s = new Setting.Slider(name, def, min, max, step, tip);
    s.set(v);
    return s;
  }

  static Setting.Toggle toggle(String name, boolean v, boolean def, String tip) {
    Setting.Toggle t = new Setting.Toggle(name, def, tip);
    t.set(v);
    return t;
  }

  static Setting.Choice choice(String name, int index, String[] names, int def, String tip) {
    Setting.Choice c = Setting.tip(new Setting.Choice(name, names[def], names), tip);
    c.set(names[Math.max(0, Math.min(names.length - 1, index))]);
    return c;
  }
}
