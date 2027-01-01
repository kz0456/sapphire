package dev.sui.config;

import dev.sui.hud.Setting;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.GameSettings;
import org.lwjgl.opengl.Display;

/**
 * The rows of the performance tab: the vanilla video options that cost the most frame time.
 */
public final class PerfOptions {
  private static boolean reload, refreshResources, save;
  private static int pendingMipmap = -1;

  private PerfOptions() {}

  public static List<Setting<?>> build() {
    GameSettings g = Minecraft.getMinecraft().gameSettings;
    List<Setting<?>> list = new ArrayList<>();
    // only for what trades looks for speed, as the picture settings are in VideoOptions
    list.add(grp("Frame rate", toggle("Limit FPS when unfocused", GlobalOptions.unfocusedLimit, true, "Lowers the frame rate while the game window is in the background so it stops using your GPU")));
    list.add(grp("Frame rate", slider("Max unfocused FPS", GlobalOptions.unfocusedFps, Defaults.UNFOCUSED_FPS, FpsContexts.UNFOCUSED_MIN, FpsContexts.UNFOCUSED_MAX, 5, "The frame rate the game drops to in the background while Limit FPS when unfocused is on. It never raises your own limit. Default 30")));
    list.add(grp("Frame rate", choice("Main menu FPS", FpsContexts.index(GlobalOptions.menuFps), FpsContexts.CHOICES, FpsContexts.index(Defaults.MENU_FPS), "Frame rate cap on the title screen and other menus outside a world. Off: your own Max Framerate (Unlimited: the screen refresh rate)")));
    list.add(grp("Frame rate", choice("Pause menu FPS", FpsContexts.index(GlobalOptions.pauseFps), FpsContexts.CHOICES, 0, "Frame rate cap while the pause menu is open. Off: the normal limit")));
    list.add(grp("Frame rate", choice("Container FPS", FpsContexts.index(GlobalOptions.containerFps), FpsContexts.CHOICES, 0, "Frame rate cap while a chest, furnace, crafting table or your inventory is open. Off: the normal limit")));
    list.add(grp("Frame rate", choice("HUD editor FPS", FpsContexts.index(GlobalOptions.hudEditorFps), FpsContexts.CHOICES, 0, "Frame rate cap while the HUD editor is open. Off: the normal limit")));
    if (dev.sui.render.GamePriority.available()) list.add(grp("Frame rate", toggle("Above normal priority", GlobalOptions.highPriority, Defaults.HIGH_PRIORITY, "Asks Windows to favour the game over ordinary background programs. Removes nearly all stutter over 4 ms in a crowd. Voice chat and recording keep working")));
    list.add(grp("Frame rate", toggle("Steady presentation", GlobalOptions.highFpsRecording, false, "Shows every frame, at an even pace, so your FPS is what you really see. Also better for recordings. Can lower your FPS and cause lag spikes or input delay")));
    list.add(grp("Frame rate", slider("HUD refresh rate", GlobalOptions.hudRefresh, Defaults.HUD_REFRESH, 20, 250, 10, "Lower rates save work by reusing HUD frames. Set to 250 to redraw every frame. Direction always follows the camera.")));
    list.add(grp("World", slider("Block entity distance", GlobalOptions.tileDistance, Defaults.TILE_DISTANCE, 8, 256, 1, "How far away chests, portals, spawners and other block entities are still drawn, in blocks. Lower is faster")));
    list.add(grp("World", slider("Entity detail distance", GlobalOptions.layerDistance, Defaults.LAYER_DISTANCE, 16, 128, 8, "Players and mobs farther than this (in blocks) are drawn without armour, held items and capes. Their bodies stay. Lower is faster in crowds. 128 (default): no limit, armour shows as far as players are drawn")));
    list.add(grp("World", slider("Dropped item distance", GlobalOptions.itemDistance, Defaults.ITEM_DISTANCE, 8, 64, 4, "Dropped items and experience orbs farther than this (in blocks) are not drawn. Lower is faster when loot piles up. The default of 64 uses the game's full range.")));
    list.add(grp("World", slider("Entity distance", GlobalOptions.entityDistance, Defaults.ENTITY_DISTANCE, 16, 256, 8, "Sets the render distance for entities other than players. The default is 48 blocks. Set it to 256 to use the game's full range.")));
    list.add(grp("World", slider("Nametag distance", GlobalOptions.nametagDistance, Defaults.NAMETAG_DISTANCE, 8, 64, 4, "Names above players and mobs are drawn only within this many blocks. Lower is faster in crowds. 64 (default): no extra limit, names show as far as vanilla draws them")));
    list.add(grp("World", slider("Glint distance", GlobalOptions.glintDistance, Defaults.GLINT_DISTANCE, 0, 64, 8, "The enchantment shine on other players, mobs and dropped items is drawn only within this many blocks. Worth up to 20% in a crowd. Your own hand and inventory always keep it. 0 removes it. 64 (default): no limit, as far as players are drawn")));
    list.add(grp("World", choice("Lazy chunk loading", GlobalOptions.chunkPace, new String[] {"Off", "Low", "Medium", "High"}, Defaults.CHUNK_PACE, "Spreads the work of loading new chunks over more frames. Higher keeps FPS steadier when you join a server, teleport or fly fast, but chunks appear a little slower. Block changes near you are never delayed")));
    list.add(grp("World", slider("Preloaded chunks", GlobalOptions.preloadedChunks, Defaults.PRELOADED_CHUNKS, 0, 16, 1, "Keep terrain from chunks the server already sent within this many chunks of you. 0 turns the cache off")));
    list.add(grp("World", toggle("Entity culling", GlobalOptions.entityCulling, true, "Players, mobs and dropped items completely behind solid blocks are not drawn, which saves a lot when a base or wall hides a crowd or loot. Names still show through walls as usual")));
    list.add(grp("World", toggle("Hide foliage", GlobalOptions.hideFoliage, false, "Does not draw tall grass, ferns, flowers, dead bushes, vines or mushrooms. Fewer things to draw, and it is easier to see players and items. Leaves stay (they follow Graphics in Video Settings)")));
    list.add(grp("World", toggle("Entity shadows", g.entityShadows, true, "The round shadow under players, mobs and items. Off saves a little in crowds")));
    list.add(grp("World", toggle("Hide stuck arrows", GlobalOptions.hideStuckArrows, Defaults.HIDE_ARROWS, "Arrows stuck in players and mobs are not drawn. Lots of them on one player cost FPS in fights")));
    list.add(grp("World", toggle("Hide arrows in the ground", GlobalOptions.hideGroundArrows, Defaults.HIDE_ARROWS, "Arrows lying in blocks are not drawn. Bow fights leave many of them around")));
    list.add(grp("World", toggle("Hide arrows in flight", GlobalOptions.hideFlyingArrows, Defaults.HIDE_ARROWS, "Arrows in the air are not drawn. They still hit; you only stop seeing them coming")));
    list.add(grp("Particles", toggle("Fewer ambient effects", GlobalOptions.fewerAmbientEffects, Defaults.FEWER_AMBIENT_EFFECTS, "Drips, torch and fire flames, void and portal particles appear a tenth as often: the game checks 100 spots around you each tick instead of 1,000")));
    list.add(grp("Particles", toggle("Particle collisions", GlobalOptions.particleCollisions, Defaults.PARTICLE_COLLISIONS, "Off: particles fly through blocks instead of bouncing off and landing on them, which saves time when there are many. Applies to new particles")));
    return list;
  }

  private static Setting.Slider slider(String name, float v, float def, float min, float max, float step, String tip) {
    Setting.Slider s = new Setting.Slider(name, def, min, max, step, tip);
    s.set(v);
    return s;
  }

  private static Setting.Toggle toggle(String name, boolean v, boolean def, String tip) {
    Setting.Toggle t = new Setting.Toggle(name, def, tip);
    t.set(v);
    return t;
  }

  private static Setting<?> grp(String group, Setting<?> s) {
    s.setGroup(group);
    return s;
  }

  private static Setting.Choice choice(String name, int index, String[] names, int def, String tip) {
    Setting.Choice c = Setting.tip(new Setting.Choice(name, names[def], names), tip);
    c.set(names[Math.max(0, Math.min(names.length - 1, index))]);
    return c;
  }

  /**
   * Writes a changed row to the game settings.
   */
  public static void apply(Setting<?> s) {
    Minecraft mc = Minecraft.getMinecraft();
    GameSettings g = mc.gameSettings;
    String n = s.name();
    if (VideoOptions.applyAnimation(s)) return;
    if (VideoOptions.applyParticle(s)) return;
    if (VideoOptions.applyPackFeature(s)) { refreshResources = true; return; }
    save = true;
    if (n.equals("Max FPS")) g.limitFramerate = Math.round((Float) s.get());
    else if (n.equals("VSync")) {
      g.enableVsync = (Boolean) s.get();
      Display.setVSyncEnabled(g.enableVsync);
    } else if (n.equals("Fullscreen")) {
      if (mc.isFullScreen() != (Boolean) s.get()) mc.toggleFullscreen();
    } else if (n.equals("Resolution")) {
      Resolution.choose(String.valueOf(s.get()));
    } else if (n.equals("GUI scale")) {
      g.guiScale = ((Setting.Choice) s).choices().indexOf(s.get());
      net.minecraft.client.gui.ScaledResolution r = new net.minecraft.client.gui.ScaledResolution(mc);
      if (mc.currentScreen != null) mc.currentScreen.setWorldAndResolution(mc, r.getScaledWidth(), r.getScaledHeight());
    } else if (n.equals("HUD scale")) {
      GlobalOptions.hudScale = ((Setting.Choice) s).choices().indexOf(s.get());
      dev.sui.hud.HudCache.dirty = true;
    } else if (n.equals("Brightness")) g.gammaSetting = (Float) s.get() / 100f;
    else if (n.equals("FOV")) g.fovSetting = (Float) s.get();
    else if (n.equals("View bobbing")) g.viewBobbing = (Boolean) s.get();
    else if (n.equals("Leaves")) {
      GlobalOptions.leavesMode = ((Setting.Choice) s).choices().indexOf(s.get());
      reload = true;
    } else if (n.equals("Clear glass")) {
      GlobalOptions.clearGlass = ((Setting.Choice) s).choices().indexOf(s.get());
      // the tick of HideBlocksModule sees the change and rebuilds the world
    } else if (n.equals("Vignette")) VideoOptions.applyVignette((Boolean) s.get());
    else if (n.equals("Dynamic FOV")) GlobalOptions.dynamicFov = (Boolean) s.get();
    else if (n.equals("Held item names")) g.heldItemTooltips = (Boolean) s.get();
    else if (n.equals("Advanced tooltips")) g.advancedItemTooltips = (Boolean) s.get();
    else if (n.equals("Block alternatives")) {
      g.allowBlockAlternatives = (Boolean) s.get();
      reload = true;
    } else if (n.equals("Mipmap levels")) pendingMipmap = Math.round((Float) s.get());
    else if (n.equals("FXAA")) VideoOptions.applyFxaa((Boolean) s.get());
    else if (n.equals("Better grass")) {
      GlobalOptions.betterGrass = (Boolean) s.get();
      reload = true;
    }
    else if (n.equals("Anisotropic filtering")) {
      VideoOptions.applyAnisotropy(1 << ((Setting.Choice) s).choices().indexOf(s.get()));
      refreshResources = true;
    }
    else if (n.equals("Entity culling")) {
      GlobalOptions.entityCulling = (Boolean) s.get();
    } else if (n.equals("Hide arrows in the ground")) {
      GlobalOptions.hideGroundArrows = (Boolean) s.get();
    } else if (n.equals("Hide arrows in flight")) {
      GlobalOptions.hideFlyingArrows = (Boolean) s.get();
    } else if (n.equals("Fewer ambient effects")) {
      GlobalOptions.fewerAmbientEffects = (Boolean) s.get();
    } else if (n.equals("Particle collisions")) {
      GlobalOptions.particleCollisions = (Boolean) s.get();
    } else if (n.equals("Hide stuck arrows")) {
      GlobalOptions.hideStuckArrows = (Boolean) s.get();
    } else if (n.equals("Hide foliage")) {
      GlobalOptions.hideFoliage = (Boolean) s.get();
      reload = true;
    } else if (n.equals("Above normal priority")) {
      GlobalOptions.highPriority = (Boolean) s.get();
      dev.sui.render.GamePriority.apply(GlobalOptions.highPriority);
    } else if (n.equals("Steady presentation")) {
      GlobalOptions.highFpsRecording = (Boolean) s.get();
    } else if (n.equals("Limit FPS when unfocused")) GlobalOptions.unfocusedLimit = (Boolean) s.get();
    else if (n.equals("Main menu FPS")) GlobalOptions.menuFps = FpsContexts.value((String) s.get());
    else if (n.equals("Pause menu FPS")) GlobalOptions.pauseFps = FpsContexts.value((String) s.get());
    else if (n.equals("Container FPS")) GlobalOptions.containerFps = FpsContexts.value((String) s.get());
    else if (n.equals("HUD editor FPS")) GlobalOptions.hudEditorFps = FpsContexts.value((String) s.get());
    else if (n.equals("Render distance")) {
      g.renderDistanceChunks = Math.round((Float) s.get());
      reload = true;
    } else if (n.equals("Block entity distance")) GlobalOptions.tileDistance = Math.round((Float) s.get());
    else if (n.equals("HUD refresh rate")) { GlobalOptions.hudRefresh = Math.round((Float) s.get()); dev.sui.hud.HudCache.dirty = true; }
    else if (n.equals("Nametag distance")) GlobalOptions.nametagDistance = Math.round((Float) s.get());
    else if (n.equals("Glint distance")) GlobalOptions.glintDistance = Math.round((Float) s.get());
    else if (n.equals("Dropped item distance")) GlobalOptions.itemDistance = Math.round((Float) s.get());
    else if (n.equals("Entity distance")) GlobalOptions.entityDistance = Math.round((Float) s.get());
    else if (n.equals("Max unfocused FPS")) GlobalOptions.unfocusedFps = FpsContexts.unfocused(Math.round((Float) s.get()));
    else if (n.equals("Entity detail distance")) GlobalOptions.layerDistance = Math.round((Float) s.get());
    else if (n.equals("Lazy chunk loading")) GlobalOptions.chunkPace = ((Setting.Choice) s).choices().indexOf(s.get());
    else if (n.equals("Preloaded chunks")) GlobalOptions.preloadedChunks = Math.round((Float) s.get());
    else if (n.equals("Fog start")) GlobalOptions.fogStart = Math.round((Float) s.get());
    else if (n.equals("Fog end")) GlobalOptions.fogEnd = Math.round((Float) s.get());
    else if (n.equals("Sky sharpness (%)")) VideoOptions.applySkySharpness(Math.round((Float) s.get()));
    else if (n.equals("Cloud height")) GlobalOptions.cloudHeight = Math.round((Float) s.get());
    else if (n.equals("Clouds")) g.clouds = ((Setting.Choice) s).choices().indexOf(s.get());
    else if (n.equals("Graphics")) {
      g.fancyGraphics = "Fancy".equals(s.get());
      reload = true;
    } else if (n.equals("Smooth lighting")) {
      g.ambientOcclusion = ((Setting.Choice) s).choices().indexOf(s.get());
      reload = true;
    }
    else if (n.equals("Entity shadows")) g.entityShadows = (Boolean) s.get();
  }

  /**
   * Sets the clear glass mode and rebuilds the chunks once.
   */

  /**
   * Sets the clear glass mode from outside the settings screens, saving it at once and rebuilding the world.
   *
   * <p>Called by reflection from the Resource Packs screen.
   *
   * @param mode 0 for off, 1 for normal glass and panes, or 2 for stained glass as well.
   */
  public static void setClearGlass(int mode) {
    GlobalOptions.clearGlass = Math.max(0, Math.min(2, mode));
    // the tick of HideBlocksModule sees the change and rebuilds the world
    if (dev.sui.Sui.config() != null && dev.sui.Sui.hud() != null) dev.sui.Sui.config().save(dev.sui.Sui.hud());
  }

  public static void flush() {
    Minecraft mc = Minecraft.getMinecraft();
    GameSettings g = mc.gameSettings;
    if (pendingMipmap >= 0 && pendingMipmap != g.mipmapLevels) g.setOptionFloatValue(GameSettings.Options.MIPMAP_LEVELS, pendingMipmap);
    pendingMipmap = -1;
    if (refreshResources) {
      refreshResources = false;
      mc.scheduleResourcesRefresh();
    }
    if (reload) {
      reload = false;
      if (mc.renderGlobal != null) mc.renderGlobal.loadRenderers();
      save = true;
    }
    if (save) {
      save = false;
      g.saveOptions();
    }
  }
}
