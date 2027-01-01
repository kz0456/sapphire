package dev.sui.config;

import com.google.gson.*;
import dev.sui.Sui;
import dev.sui.hud.*;
import java.io.*;
import java.util.function.Consumer;

public final class ConfigStore {
  private final File file;
  private final File selection;
  private final ProfileFiles profiles;
  private String active = "Default";
  private JsonObject factory;
  private boolean needsUnreadableCopy;

  /**
   * The saved settings of modules that do not exist right now.
   */
  private JsonObject absent = new JsonObject();

  public ConfigStore(File file) {
    this.file = file;
    File directory = new File(file.getParentFile(), "sui");
    profiles = new ProfileFiles(new File(directory, "profiles"));
    selection = new File(directory, "selected-profile.json");
  }

  public ProfileFiles profiles() { return profiles; }
  public String activeProfile() { return active; }

  public void load(HudManager manager) {
    factory = snapshot(manager);
    if (selection.isFile()) {
      try {
        String selected = JsonFiles.read(selection).get("name").getAsString();
        if (!"Default".equals(selected)) {
          ProfileFiles.ensureName(selected);
          applyProfile(manager, profiles.load(selected));
          active = selected;
          return;
        }
      } catch (Exception error) {
        apply(manager, factory);
        Sui.reportOnce("selected profile", error);
      }
    }
    if (file.isFile()) {
      try {
        applyProfile(manager, JsonFiles.read(file));
      } catch (Exception error) {
        keepUnreadable();
        apply(manager, factory);
        Sui.reportOnce("config load", error);
      }
    }
  }

  /**
   * Returns the Default settings file, or the shipped settings when it is missing or cannot be read.
   */
  private JsonObject defaultFile() {
    if (!file.isFile()) return factory;
    try {
      return JsonFiles.read(file);
    } catch (IOException | RuntimeException error) {
      keepUnreadable();
      Sui.reportOnce("config load", error);
      return factory;
    }
  }

  /**
   * Copies a file that could not be read, as the next save replaces it.
   */
  private void keepUnreadable() {
    needsUnreadableCopy = true;
    try {
      copyBeforeWrite();
    } catch (IOException | RuntimeException error) {
      Sui.reportOnce("unreadable config copy", error);
    }
  }

  private void copyBeforeWrite() throws IOException {
    if (!needsUnreadableCopy) return;
    if (!java.nio.file.Files.notExists(file.toPath())) JsonFiles.keepCopy(file, ".unreadable");
    needsUnreadableCopy = false;
  }

  private void applyProfile(HudManager manager, JsonObject profile) {
    apply(manager, factory);
    apply(manager, profile);
  }

  public void select(HudManager manager, String name) throws IOException {
    if (active.equals(name)) return;
    JsonObject previous = snapshot(manager);
    writeCurrent(previous);
    JsonObject target = "Default".equals(name) ? defaultFile() : profiles.load(name);
    try {
      applyProfile(manager, target);
      remember(name);
    } catch (IOException | RuntimeException error) {
      apply(manager, previous);
      throw error;
    }
    refreshProfile(previous);
  }

  private void remember(String name) throws IOException {
    JsonObject marker = new JsonObject();
    marker.addProperty("name", name);
    JsonFiles.writeAtomic(selection, marker);
    active = name;
  }

  public void createProfile(HudManager manager, String name) throws IOException {
    requireCustom(name);
    JsonObject state = snapshot(manager);
    writeCurrent(state);
    profiles.create(name, state);
    try {
      remember(name);
    } catch (IOException error) {
      profiles.delete(name);
      throw error;
    }
    clearSessionSwitches(manager);
  }

  public void renameProfile(String from, String to) throws IOException {
    requireCustom(to);
    profiles.rename(from, to);
    if (from.equals(active)) {
      try {
        remember(to);
      } catch (IOException error) {
        profiles.rename(to, from);
        throw error;
      }
    }
  }

  public void deleteProfile(HudManager manager, String name) throws IOException {
    if (name.equals(active)) select(manager, "Default");
    profiles.delete(name);
  }

  /**
   * Restores the shipped settings and keeps the player's previous Default as a named profile.
   */
  public void restoreDefault(HudManager manager) throws IOException {
    if (!"Default".equals(active)) throw new IllegalStateException("Select Default first");
    JsonObject previous = snapshot(manager);
    if (previous.equals(factory)) return;
    copyBeforeWrite();
    String backup = "Previous default";
    for (int n = 2; profiles.existing(backup) != null; n++) backup = "Previous default " + n;
    profiles.create(backup, previous);
    try {
      apply(manager, factory);
      writeCurrent(snapshot(manager));
    } catch (IOException | RuntimeException error) {
      apply(manager, previous);
      throw error;
    }
    refreshProfile(previous);
  }

  private static void refreshProfile(JsonObject previous) {
    dev.sui.hud.HudCache.dirty = true;
    try {
      VideoOptions.profileChanged(previous.getAsJsonObject("options"));
    } catch (RuntimeException | LinkageError error) {
      Sui.reportOnce("profile video settings", error);
    }
  }

  private static void requireCustom(String name) {
    ProfileFiles.ensureName(name);
    if ("Default".equalsIgnoreCase(name)) throw new IllegalArgumentException("Choose a name other than Default");
  }

  private void writeCurrent(JsonObject state) throws IOException {
    if ("Default".equals(active)) {
      copyBeforeWrite();
      // snapshots with offsets still waiting for unit conversion must keep their original layout
      JsonFiles.writeAtomic(file, factory != null && version(state) >= 5 ? DefaultProfileChanges.between(factory, state) : state);
    } else profiles.save(active, state);
  }

  /**
   * Reads a saved value into a setting.
   *
   * <p>A value of the wrong kind is skipped, and the setting keeps its value.
   */
  @SuppressWarnings({"rawtypes", "unchecked"})
  private static void readSetting(JsonObject values, Setting setting) {
    read(values, setting.name(), value -> {
      if (setting instanceof Setting.Toggle) setting.set(bool(value));
      else if (setting instanceof Setting.Slider) {
        float number = value.getAsFloat();
        if (Float.isFinite(number)) setting.set(number);
      } else if (setting instanceof Setting.Color) setting.set(value.getAsInt());
      else if (setting instanceof Setting.Choice) setting.set(choiceValue(value, (Setting.Choice) setting));
      else if (setting instanceof Setting.Text) setting.set(value.getAsString());
      else if (setting instanceof Setting.Key && !((Setting.Key) setting).bound()) setting.set(value.getAsInt());
    });
  }

  /**
   * Returns the saved format version, or 0 when there is none or it cannot be read.
   */
  private static int version(JsonObject root) {
    try {
      return root != null && root.has("version") ? root.get("version").getAsInt() : 0;
    } catch (RuntimeException error) {
      return 0;
    }
  }

  /**
   * Converts a saved switch to the value of a choice.
   *
   * <p>True becomes "Always" or "On", and false becomes "Off". A value the choice does not have is ignored by
   * {@code Choice.set}.
   */
  private static String choiceValue(JsonElement value, Setting.Choice choice) {
    if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean())
      return !value.getAsBoolean() ? "Off" : choice.choices().contains("Always") ? "Always" : "On";
    return value.getAsString();
  }

  public void save(HudManager manager) {
    try {
      writeCurrent(snapshot(manager));
    } catch (Throwable error) {
      Sui.reportOnce("config save", error);
    }
  }

  private static void writeSetting(JsonObject result, Setting<?> setting) {
    Object value = setting.userValue();
    if (value instanceof Boolean) result.addProperty(setting.name(), (Boolean) value);
    else if (value instanceof Number) result.addProperty(setting.name(), (Number) value);
    else if (value instanceof String) result.addProperty(setting.name(), (String) value);
  }

  private static JsonObject saved(AbstractHudModule module) {
    JsonObject data = new JsonObject();
    data.addProperty("enabled", module.rememberEnabled() && module.userEnabled());
    data.addProperty("hudVisible", module.hudVisible());
    data.addProperty("anchor", module.anchor().name());
    data.addProperty("x", module.offsetX());
    data.addProperty("y", module.offsetY());
    data.addProperty("scale", module.scale());
    JsonObject settings = new JsonObject();
    for (Setting<?> setting : module.settings()) writeSetting(settings, setting);
    data.add("settings", settings);
    return data;
  }

  public JsonObject snapshot(HudManager manager) {
    JsonObject modules = new JsonObject();
    for (AbstractHudModule module : manager.modules()) {
      modules.add(module.name(), saved(module));
    }
    for (String name : names(absent)) if (!modules.has(name)) modules.add(name, absent.get(name));
    JsonObject root = new JsonObject();
    root.addProperty("version", dev.sui.hud.HudManager.layoutVersion());
    JsonObject options = new JsonObject();
    options.addProperty("hudScale", GlobalOptions.hudScale);
    options.addProperty("hideAchievements", GlobalOptions.hideAchievements);
    options.addProperty("minimalViewBobbing", GlobalOptions.minimalViewBobbing);
    options.addProperty("textShadow", GlobalOptions.textShadow);
    options.addProperty("heartFlashing", GlobalOptions.heartFlashing);
    options.addProperty("menuBackground", GlobalOptions.menuBackground);
    options.addProperty("menuBackgroundPlace", GlobalOptions.menuBackgroundPlace);
    options.addProperty("borderless", GlobalOptions.borderless);
    options.addProperty("chunkPace", GlobalOptions.chunkPace);
    options.addProperty("preloadedChunks", GlobalOptions.preloadedChunks);
    options.addProperty("tileDistance", GlobalOptions.tileDistance);
    options.addProperty("layerDistance", GlobalOptions.layerDistance);
    options.addProperty("itemDistance", GlobalOptions.itemDistance);
    options.addProperty("entityDistance", GlobalOptions.entityDistance);
    options.addProperty("nametagDistance", GlobalOptions.nametagDistance);
    options.addProperty("glintDistance", GlobalOptions.glintDistance);
    options.addProperty("hudRefresh", GlobalOptions.hudRefresh);
    options.addProperty("unfocusedLimit", GlobalOptions.unfocusedLimit);
    options.addProperty("unfocusedFps", GlobalOptions.unfocusedFps);
    options.addProperty("menuFps", GlobalOptions.menuFps);
    options.addProperty("pauseFps", GlobalOptions.pauseFps);
    options.addProperty("containerFps", GlobalOptions.containerFps);
    options.addProperty("hudEditorFps", GlobalOptions.hudEditorFps);
    options.addProperty("hideFoliage", GlobalOptions.hideFoliage);
    options.addProperty("hideStuckArrows", GlobalOptions.hideStuckArrows);
    options.addProperty("hideGroundArrows", GlobalOptions.hideGroundArrows);
    options.addProperty("hideFlyingArrows", GlobalOptions.hideFlyingArrows);
    options.addProperty("fewerAmbientEffects", GlobalOptions.fewerAmbientEffects);
    options.addProperty("particleCollisions", GlobalOptions.particleCollisions);
    options.addProperty("highPriority", GlobalOptions.highPriority);
    options.addProperty("highFpsRecording", GlobalOptions.highFpsRecording);
    options.addProperty("leavesMode", GlobalOptions.leavesMode);
    options.addProperty("clearGlass", GlobalOptions.clearGlass);
    options.addProperty("resolution", GlobalOptions.resolution);
    options.addProperty("fogStart", GlobalOptions.fogStart);
    options.addProperty("fogEnd", GlobalOptions.fogEnd);
    options.addProperty("cloudHeight", GlobalOptions.cloudHeight);
    options.addProperty("skySharpness", GlobalOptions.skySharpness);
    options.addProperty("anisotropy", GlobalOptions.anisotropy);
    options.addProperty("fxaa", GlobalOptions.fxaa);
    options.addProperty("betterGrass", GlobalOptions.betterGrass);
    options.addProperty("vignette", GlobalOptions.vignette);
    options.addProperty("dynamicFov", GlobalOptions.dynamicFov);
    com.google.gson.JsonObject packFeatures = new com.google.gson.JsonObject();
    for (java.util.Map.Entry<String, Boolean> feature : GlobalOptions.packFeatures.entrySet()) packFeatures.addProperty(feature.getKey(), feature.getValue());
    options.add("packFeatures", packFeatures);
    options.addProperty("entityCulling", GlobalOptions.entityCulling);
    JsonArray recent = new JsonArray();
    for (Integer c : GlobalOptions.recentColors) recent.add(new JsonPrimitive(c));
    options.add("recentColors", recent);
    JsonArray disabledAnimations = new JsonArray();
    for (String key : GlobalOptions.disabledAnimations) disabledAnimations.add(new JsonPrimitive(key));
    options.add("disabledAnimations", disabledAnimations);
    JsonObject style = new JsonObject();
    for (Setting<?> setting : GlobalStyle.build(manager.modules())) writeSetting(style, setting);
    root.add("hudStyle", style);
    root.add("options", options);
    root.add("modules", modules);
    return root;
  }

  private static void read(JsonObject object, String key, Consumer<JsonPrimitive> apply) {
    readValue(key, object.get(key), apply);
  }

  private static void readValue(String key, JsonElement value, Consumer<JsonPrimitive> apply) {
    if (value == null) return;
    try {
      apply.accept(value.getAsJsonPrimitive());
    } catch (RuntimeException error) {
      Sui.reportOnce("config value: " + key, error);
    }
  }

  private static boolean bool(JsonPrimitive value) {
    if ("true".equalsIgnoreCase(value.getAsString())) return true;
    if ("false".equalsIgnoreCase(value.getAsString())) return false;
    throw new IllegalArgumentException("Invalid boolean");
  }

  private static void readOptions(JsonObject options, int version) {
    read(options, "hideAchievements", v -> GlobalOptions.hideAchievements = bool(v));
    read(options, "minimalViewBobbing", v -> GlobalOptions.minimalViewBobbing = bool(v));
    if (options.has("recentColors") && options.get("recentColors").isJsonArray()) {
      GlobalOptions.recentColors.clear();
      for (JsonElement color : options.getAsJsonArray("recentColors"))
        readValue("recentColors", color, v -> GlobalOptions.recentColors.add(v.getAsInt()));
    }
    read(options, "unfocusedLimit", v -> GlobalOptions.unfocusedLimit = bool(v));
    read(options, "unfocusedFps", v -> GlobalOptions.unfocusedFps = FpsContexts.unfocused(v.getAsInt()));
    // profiles from before version 5 have every default written out, which is 120 for menus
    read(options, "menuFps", v -> GlobalOptions.menuFps = version < 5 && v.getAsInt() == 120 ? FpsContexts.REFRESH : v.getAsInt());
    read(options, "pauseFps", v -> GlobalOptions.pauseFps = v.getAsInt());
    read(options, "containerFps", v -> GlobalOptions.containerFps = v.getAsInt());
    read(options, "hudEditorFps", v -> GlobalOptions.hudEditorFps = v.getAsInt());
    read(options, "entityCulling", v -> GlobalOptions.entityCulling = bool(v));
    read(options, "betterGrass", v -> GlobalOptions.betterGrass = bool(v));
    read(options, "fxaa", v -> GlobalOptions.fxaa = bool(v));
    read(options, "anisotropy", v -> GlobalOptions.anisotropy = v.getAsInt());
    read(options, "fogStart", v -> GlobalOptions.fogStart = v.getAsInt());
    read(options, "fogEnd", v -> GlobalOptions.fogEnd = v.getAsInt());
    read(options, "cloudHeight", v -> GlobalOptions.cloudHeight = v.getAsInt());
    read(options, "skySharpness", v -> GlobalOptions.skySharpness = Math.max(0, Math.min(100, v.getAsInt())));
    read(options, "leavesMode", v -> GlobalOptions.leavesMode = v.getAsInt());
    read(options, "resolution", v -> GlobalOptions.resolution = v.getAsString());
    read(options, "clearGlass", v -> GlobalOptions.clearGlass = Math.max(0, Math.min(2, v.getAsInt())));
    read(options, "vignette", v -> GlobalOptions.vignette = bool(v));
    read(options, "dynamicFov", v -> GlobalOptions.dynamicFov = bool(v));
    JsonObject features = child(options, "packFeatures");
    if (features != null) {
      GlobalOptions.packFeatures.clear();
      for (java.util.Map.Entry<String, JsonElement> feature : features.entrySet())
        readValue(feature.getKey(), feature.getValue(), v -> GlobalOptions.packFeatures.put(feature.getKey(), bool(v)));
    }
    read(options, "highPriority", v -> GlobalOptions.highPriority = bool(v));
    read(options, "highFpsRecording", v -> GlobalOptions.highFpsRecording = bool(v));
    read(options, "hideFoliage", v -> GlobalOptions.hideFoliage = bool(v));
    read(options, "hideStuckArrows", v -> GlobalOptions.hideStuckArrows = bool(v));
    read(options, "hideGroundArrows", v -> GlobalOptions.hideGroundArrows = bool(v));
    read(options, "hideFlyingArrows", v -> GlobalOptions.hideFlyingArrows = bool(v));
    read(options, "fewerAmbientEffects", v -> GlobalOptions.fewerAmbientEffects = bool(v));
    read(options, "particleCollisions", v -> GlobalOptions.particleCollisions = bool(v));
    read(options, "tileDistance", v -> {
      int blocks = v.getAsInt();
      // earlier profiles used 64 to leave the vanilla range untouched
      GlobalOptions.tileDistance = version < 3 && blocks >= 64 ? 256 : blocks;
    });
    read(options, "layerDistance", v -> GlobalOptions.layerDistance = v.getAsInt());
    read(options, "itemDistance", v -> GlobalOptions.itemDistance = v.getAsInt());
    read(options, "entityDistance", v -> GlobalOptions.entityDistance = v.getAsInt());
    read(options, "nametagDistance", v -> GlobalOptions.nametagDistance = v.getAsInt());
    read(options, "glintDistance", v -> GlobalOptions.glintDistance = v.getAsInt());
    read(options, "hudRefresh", v -> GlobalOptions.hudRefresh = v.getAsInt());
    read(options, "hudScale", v -> GlobalOptions.hudScale = Math.max(0, Math.min(2, v.getAsInt())));
    read(options, "chunkPace", v -> GlobalOptions.chunkPace = v.getAsInt());
    read(options, "preloadedChunks", v -> GlobalOptions.preloadedChunks = Math.max(0, Math.min(16, v.getAsInt())));
    read(options, "borderless", v -> GlobalOptions.borderless = bool(v));
    read(options, "textShadow", v -> GlobalOptions.textShadow = bool(v));
    read(options, "heartFlashing", v -> GlobalOptions.heartFlashing = Math.max(0, Math.min(2, v.getAsInt())));
    read(options, "menuBackground", v -> GlobalOptions.menuBackground = dev.sui.gui.MenuBackground.known(v.getAsString()));
    read(options, "menuBackgroundPlace", v -> GlobalOptions.menuBackgroundPlace = v.getAsString());
    if (options.has("disabledAnimations") && options.get("disabledAnimations").isJsonArray()) {
      GlobalOptions.disabledAnimations.clear();
      for (JsonElement key : options.getAsJsonArray("disabledAnimations"))
        readValue("disabledAnimations", key, v -> GlobalOptions.disabledAnimations.add(v.getAsString()));
    }
  }

  private static void clearSessionSwitches(HudManager manager) {
    for (AbstractHudModule module : manager.modules()) if (!module.rememberEnabled()) module.enabled(false);
  }

  public void apply(HudManager manager, JsonObject root) {
    clearSessionSwitches(manager);
    if (root == null) root = new JsonObject();
    int version = version(root);
    JsonElement overrides = root.get("overridesOnly");
    boolean overridesOnly = version >= 5 && overrides instanceof JsonPrimitive && overrides.getAsBoolean();
    JsonObject options = child(root, "options");
    if (options != null) readOptions(options, version);
    JsonObject modules = child(root, "modules");
    if (modules == null) modules = new JsonObject();
    // a module saved as something other than an object is left out
    for (String name : names(modules)) {
      JsonObject card = child(modules, name);
      if (card == null) modules.remove(name);
      else if (card.has("settings") && !card.get("settings").isJsonObject()) card.remove("settings");
    }
    try {
      migrateSprintSneak(modules);
      migrateAlwaysSprint(child(child(modules, "Toggle sprint"), "settings"));
      migratePing(child(modules, "Ping"));
      JsonObject look = child(child(modules, "Scoreboard"), "settings");
      if (!overridesOnly && look != null && !look.has("Header color")) read(look, "Background color", v -> {
        int body = v.getAsInt();
        look.addProperty("Header color", (Math.min(255, (body >>> 24) * 6 / 5) << 24) | (body & 0xFFFFFF));
      });
      CardRenames.moveCards(modules);
      // older profiles kept this preference in Overlay Tweaks, even when the module was off
      if (options == null || !options.has("minimalViewBobbing")) {
        JsonObject overlay = child(child(modules, "Overlay Tweaks"), "settings");
        if (overlay != null) read(overlay, "Minimal view bobbing", v -> GlobalOptions.minimalViewBobbing = bool(v));
      }
      migrateHeartFlashing(options, modules);
      resetRewrittenCards(version, modules);
      if (version < 4) dev.sui.feature.EarlierSettings.migrate(modules);
      if (version < 6) dev.sui.feature.chat.ChatModule.placeByDefault(child(modules, "Chat"));
    } catch (RuntimeException error) {
      Sui.reportOnce("config migration", error);
    }
    absent = new JsonObject();
    for (String name : names(modules)) if (manager.find(name) == null) absent.add(name, modules.get(name));
    // offsets saved before the HUD got its own units (HudSpace) are in GUI units
    boolean guiUnitOffsets = version < 5 && modules.entrySet().size() > 0;
    for (AbstractHudModule module : manager.modules()) {
      JsonObject data = child(modules, module.name());
      if (data == null) {
        // a module added later is not in the shipped settings
        if (root == factory) {
          module.enabled(false);
          module.resetSettings();
        }
        continue;
      }
      try {
        readModule(module, data, overridesOnly);
      } catch (RuntimeException error) {
        Sui.reportOnce("config module: " + module.name(), error);
      }
    }
    dev.sui.hud.HudManager.offsetsInGuiUnits(guiUnitOffsets);
    dev.sui.hud.HudManager.scalesInWholePixels(version < 6 && modules.entrySet().size() > 0);
    try {
      JsonObject style = child(root, "hudStyle");
      if (style == null) {
        GlobalStyle.readLegacy(manager.modules(), modules);
      } else {
        for (Setting<?> setting : GlobalStyle.build(manager.modules())) {
          readSetting(style, setting);
          GlobalStyle.remember(setting);
        }
      }
    } catch (RuntimeException error) {
      Sui.reportOnce("config HUD style", error);
    }
  }

  /**
   * Applies the saved settings of a module that was added while the game runs.
   */
  public void added(AbstractHudModule module) {
    JsonObject data = child(absent, module.name());
    if (data == null) return;
    absent.remove(module.name());
    try {
      readModule(module, data, false);
    } catch (RuntimeException error) {
      Sui.reportOnce("config module: " + module.name(), error);
    }
  }

  /**
   * Keeps the settings of a module that is about to be removed.
   */
  public void removed(AbstractHudModule module) { absent.add(module.name(), saved(module)); }

  private static void readModule(AbstractHudModule module, JsonObject data, boolean overridesOnly) {
    if (module.rememberEnabled()) read(data, "enabled", v -> module.enabled(bool(v)));
    read(data, "hudVisible", v -> module.hudVisible(bool(v)));
    read(data, "anchor", v -> module.anchor(Anchor.valueOf(v.getAsString())));
    if (data.has("x") && data.has("y")) {
      read(data, "x", x -> read(data, "y", y -> {
        float dx = x.getAsFloat(), dy = y.getAsFloat();
        if (Float.isFinite(dx) && Float.isFinite(dy)) module.offset(dx, dy);
      }));
    }
    read(data, "scale", v -> {
      float scale = v.getAsFloat();
      if (Float.isFinite(scale)) module.scale(scale);
    });
    JsonObject settings = child(data, "settings");
    dev.sui.feature.RenamedSettings.apply(module.name(), settings);
    if (settings != null)
      for (Setting<?> setting : module.settings()) readSetting(settings, setting);
  }

  /**
   * Returns the object member {@code key} of {@code parent}, or null when it is absent or not an object.
   */
  private static JsonObject child(JsonObject parent, String key) {
    if (parent == null) return null;
    JsonElement value = parent.get(key);
    return value != null && value.isJsonObject() ? value.getAsJsonObject() : null;
  }

  /**
   * Drops the old settings of the cards that were redesigned in version 2.
   *
   * <p>Whether each card is on, its place and size, and its shared HUD look are kept.
   */
  private static final String[] REWRITTEN_CARDS = {"Zoom", "Time Changer", "Nametags", "CrashPatch", "Hitboxes",
      "Crosshair", "FOVChanger", "SoundTweaks", "Screenshot Message Enhancer", "DamageTint", "Freelook",
      "Overlay Tweaks", "Render Tweaks", "Confirm Disconnect", "Scroll Tweaks", "Numerical Enchantments"};

  private static java.util.List<String> names(JsonObject object) {
    java.util.List<String> out = new java.util.ArrayList<>();
    for (java.util.Map.Entry<String, JsonElement> entry : object.entrySet()) out.add(entry.getKey());
    return out;
  }

  private static final java.util.Set<String> SHARED_LOOK = new java.util.HashSet<>(java.util.Arrays.asList("Hold to show",
      "Background", "Background color", "Corner radius", "Padding", "Border", "Border color", "Chroma border", "Text color",
      "Chroma text", "Chroma speed", "Text shadow", "Minecraft font", "Brackets"));

  private static void resetRewrittenCards(int version, JsonObject modules) {
    if (version >= 2) return;
    for (String card : REWRITTEN_CARDS) {
      JsonObject data = modules.getAsJsonObject(card);
      JsonObject settings = data == null ? null : data.getAsJsonObject("settings");
      if (settings == null) continue;
      // the shared HUD look (box, border, colors, shadow, font) follows the player's style and is kept
      for (String key : names(settings))
        if (!SHARED_LOOK.contains(key)) settings.remove(key);
    }
  }

  /**
   * Moves heart flashing from BetterHurtCam and Old Animations to the general settings.
   *
   * <p>A profile without the new setting keeps the blink of those cards, or of the shipped ones when it does not mention
   * them.
   */
  private void migrateHeartFlashing(JsonObject options, JsonObject modules) {
    if (options != null && options.has("heartFlashing")) return;
    JsonObject shipped = child(factory, "modules");
    if (cardOn(modules, shipped, "BetterHurtCam") && !oldSwitch(modules, "BetterHurtCam", "Health bar blinking")) GlobalOptions.heartFlashing = 0;
    else if (cardOn(modules, shipped, "Old Animations") && oldSwitch(modules, "Old Animations", "Health Flashing")) GlobalOptions.heartFlashing = 2;
    else GlobalOptions.heartFlashing = 1;
  }

  /**
   * Whether the profile has the card on, or the shipped settings when it does not say.
   */
  private static boolean cardOn(JsonObject modules, JsonObject shipped, String card) {
    JsonObject saved = child(modules, card);
    return saved != null && saved.has("enabled") ? isOn(saved) : isOn(child(shipped, card));
  }

  /**
   * Returns a card's old switch from the profile, or true when it is not there.
   */
  private static boolean oldSwitch(JsonObject modules, String card, String name) {
    JsonObject settings = child(child(modules, card), "settings");
    JsonElement value = settings == null ? null : settings.get(name);
    return value == null || !value.isJsonPrimitive() || !"false".equalsIgnoreCase(value.getAsString());
  }

  /**
   * Merges "Always sprint" and "Toggle sneak" into the "Toggle sprint" module.
   *
   * <p>The module is on if either was, and takes the position of the one that was on.
   */
  private static void migrateSprintSneak(JsonObject modules) {
    if (modules.has("Toggle sprint")) return;
    JsonObject sneak = modules.getAsJsonObject("Toggle sneak"), always = modules.getAsJsonObject("Always sprint");
    if (sneak == null && always == null) return;
    boolean sneakOn = isOn(sneak), alwaysOn = isOn(always);
    JsonObject place = sneakOn || always == null ? sneak : always;
    JsonObject merged = new JsonObject();
    merged.addProperty("enabled", sneakOn || alwaysOn);
    for (String key : new String[] {"hudVisible", "anchor", "x", "y", "scale"})
      if (place != null && place.has(key)) merged.add(key, place.get(key));
    JsonObject settings = new JsonObject();
    settings.addProperty("Sprint", alwaysOn ? "Always" : "Off");
    settings.addProperty("Toggle sneak", sneakOn);
    JsonObject old = sneak == null ? null : sneak.getAsJsonObject("settings");
    if (old != null && old.has("Sneak in containers")) settings.add("Sneak in containers", old.get("Sneak in containers"));
    JsonObject shown = place == null ? null : place.getAsJsonObject("settings");
    if (shown != null && shown.has("Show label")) settings.add("Show label", shown.get("Show label"));
    merged.add("settings", settings);
    modules.add("Toggle sprint", merged);
  }

  /**
   * Moves the "Always" sprint mode to its own "Always sprint" switch, and sets the mode back to Toggle.
   */
  private static void migrateAlwaysSprint(JsonObject settings) {
    JsonElement sprint = settings == null ? null : settings.get("Sprint");
    if (sprint == null || !sprint.isJsonPrimitive() || !"Always".equals(sprint.getAsString())) return;
    settings.addProperty("Always sprint", true);
    settings.addProperty("Sprint", "Toggle");
  }

  private static boolean isOn(JsonObject module) {
    JsonElement value = module == null ? null : module.get("enabled");
    return value != null && value.isJsonPrimitive() && value.getAsBoolean();
  }

  private static void migratePing(JsonObject card) {
    JsonObject settings = card == null ? null : card.getAsJsonObject("settings");
    if (settings == null || !settings.has("Color by value") || settings.has("Color by ping")) return;
    settings.add("Color by ping", settings.get("Color by value"));
    if (settings.has("Below color")) settings.add("Low ping color", settings.get("Below color"));
    if (settings.has("At or above color")) {
      settings.add("High ping color", settings.get("At or above color"));
      settings.add("Extreme ping color", settings.get("At or above color"));
    }
    if (settings.has("Text color")) {
      settings.add("Number color", settings.get("Text color"));
      settings.add("Medium ping color", settings.get("Text color"));
    }
    settings.addProperty("Source", "Tab list");
  }

  public File file() {
    return file;
  }
}
