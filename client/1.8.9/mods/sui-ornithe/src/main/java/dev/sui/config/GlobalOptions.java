package dev.sui.config;

/**
 * The settings of the client that are not tied to one module.
 */
public final class GlobalOptions {
  /**
   * Whether the achievement toast is hidden.
   */
  public static volatile boolean hideAchievements;

  /**
   * Whether the camera stays steady while the hand moves, with vanilla bobbing on.
   */
  public static volatile boolean minimalViewBobbing;

  /**
   * Whether text in the vanilla font has a drop shadow.
   */
  public static volatile boolean textShadow = true;

  /**
   * How hearts blink after damage, where 0 is never, 1 is the game's own way and 2 is the 1.7 blink.
   */
  public static volatile int heartFlashing = 2;

  /**
   * The background behind the title screen and menus, as one of MenuBackground's names.
   */
  public static volatile String menuBackground = "cherry";

  /**
   * Where the player's own background is, as written by BackgroundPlace.
   */
  public static volatile String menuBackgroundPlace = "";

  /**
   * The colors picked last, newest first.
   */
  public static final java.util.List<Integer> recentColors = new java.util.concurrent.CopyOnWriteArrayList<>();

  public static void pushRecentColor(int argb) {
    recentColors.remove(Integer.valueOf(argb));
    recentColors.add(0, argb);
    while (recentColors.size() > 8) recentColors.remove(recentColors.size() - 1);
  }

  /**
   * Whether the sides of grass blocks use the top texture.
   */
  public static volatile boolean betterGrass;

  /**
   * Whether FXAA is on.
   */
  public static volatile boolean fxaa;

  /**
   * The level of anisotropic filtering, where 1 is off.
   */
  public static volatile int anisotropy = 1;

  /**
   * The quality of leaves, where 0 follows Graphics, 1 is fast and 2 is fancy.
   */
  public static volatile int leavesMode;

  /**
   * The clear glass mode, where 0 is off, 1 is normal glass and panes, and 2 is also stained glass.
   *
   * <p>Those blocks are not drawn in the world.
   */
  public static volatile int clearGlass;

  /**
   * The fullscreen resolution as "WIDTHxHEIGHT", or empty for the monitor's own (see {@link Resolution}).
   */
  public static volatile String resolution = "";

  /**
   * The start and end of the distance fog in percent of the render distance.
   */
  public static volatile int fogStart = 75, fogEnd = 100;

  /**
   * The height of the clouds.
   */
  public static volatile int cloudHeight = 128;

  /**
   * The sharpness of a resource pack's custom sky in percent, where 0 is the pack's own picture.
   */
  public static volatile int skySharpness;

  /**
   * Whether Fancy graphics darken the edges of the screen.
   */
  public static volatile boolean vignette = true;

  /**
   * Whether sprinting, flying, speed, slowness and a drawn bow change the view (see {@link DynamicFov}).
   */
  public static volatile boolean dynamicFov = true;

  /**
   * The switched resource pack features, by the system property the renderer reads.
   */
  public static final java.util.Map<String, Boolean> packFeatures = new java.util.concurrent.ConcurrentHashMap<String, Boolean>();

  /**
   * Whether the game runs at Windows' "Above normal" process priority.
   */
  public static volatile boolean highPriority = true;

  /**
   * Whether every frame is shown, evenly spaced, for the real frame rate and for recorders ("Steady presentation").
   */
  public static volatile boolean highFpsRecording;

  /**
   * Whether the frame rate is capped at {@link #unfocusedFps} while the window is not focused.
   */
  public static volatile boolean unfocusedLimit = true;

  /**
   * The frame rate of the unfocused limit, 15 to 240.
   *
   * <p>Only ever lowers the player's own limit.
   */
  public static volatile int unfocusedFps = Defaults.UNFOCUSED_FPS;

  /**
   * The frame rate caps for the main menu, pause menu, containers and HUD editor, where 0 is off (see
   * {@link FpsContexts}).
   */
  public static volatile int menuFps, pauseFps, containerFps, hudEditorFps;

  /**
   * Whether tall grass, flowers, ferns, dead bushes, vines and mushrooms are left out of the chunk meshes.
   */
  public static volatile boolean hideFoliage;

  /**
   * Whether arrows stuck in players and mobs are hidden.
   */
  public static volatile boolean hideStuckArrows;

  /**
   * Whether arrows lying in blocks are hidden.
   */
  public static volatile boolean hideGroundArrows;

  /**
   * Whether arrows in the air are hidden.
   */
  public static volatile boolean hideFlyingArrows;

  /**
   * Whether ambient block effects (drips, flames, void particles) try 100 spots a tick instead of 1,000.
   */
  public static volatile boolean fewerAmbientEffects;

  /**
   * Whether new particles collide with blocks.
   */
  public static volatile boolean particleCollisions = true;

  /**
   * Whether players and mobs fully behind solid blocks are skipped.
   *
   * <p>Their names are still drawn.
   */
  public static volatile boolean entityCulling = true;

  /**
   * Whether the window is in borderless fullscreen.
   */
  public static volatile boolean borderless;

  /**
   * How much chunk updates are spread out, from 0 (off) to 3 (high).
   */
  public static volatile int chunkPace;
  public static volatile int preloadedChunks;

  /**
   * The maximum distance for block entities.
   *
   * <p>At 256 each renderer uses its vanilla limit.
   */
  public static volatile int tileDistance = Defaults.TILE_DISTANCE;

  /**
   * The distance in blocks beyond which players and mobs are drawn without armor, held items and other layers.
   *
   * <p>128 or more is off.
   */
  public static volatile int layerDistance = Defaults.LAYER_DISTANCE;

  /**
   * The distance in blocks beyond which dropped items and experience orbs are hidden.
   *
   * <p>64 or more is vanilla.
   */
  public static volatile int itemDistance = Defaults.ITEM_DISTANCE;

  /**
   * The distance in blocks beyond which entities other than players are hidden.
   *
   * <p>256 or more is off.
   */
  public static volatile int entityDistance = Defaults.ENTITY_DISTANCE;

  /**
   * The distance in blocks beyond which names above players and mobs are hidden.
   *
   * <p>64 or more is vanilla.
   */
  public static volatile int nametagDistance = Defaults.NAMETAG_DISTANCE;

  /**
   * The distance in blocks beyond which other players, mobs and dropped items have no enchantment glint.
   *
   * <p>64 is vanilla, and 0 removes it.
   */
  public static volatile int glintDistance = Defaults.GLINT_DISTANCE;

  /**
   * The size of a HUD unit, where 0 is two pixels (four above GUI scale 4), 1 is always two pixels and 2 is a GUI unit
   * (see {@link HudSpace}).
   */
  public static volatile int hudScale;

  /**
   * How many times a second the HUD is redrawn, being reused in between.
   *
   * <p>250 redraws it every frame.
   */
  public static volatile int hudRefresh = Defaults.HUD_REFRESH;

  /**
   * The animations that are switched off.
   *
   * <p>An effect missing from the config is on.
   */
  public static final java.util.Set<String> disabledAnimations =
      java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<String, Boolean>());

  public static boolean animationEnabled(String key) { return !disabledAnimations.contains(key); }

  public static void animationEnabled(String key, boolean enabled) {
    if (enabled) disabledAnimations.remove(key); else disabledAnimations.add(key);
  }

  public static int chunkPaceEvery() {
    return 1 << Math.max(0, Math.min(3, chunkPace));
  }

  /**
   * Returns how many finished chunks are shown per frame, where 0 is no limit.
   */
  public static int lazyUploadsPerFrame() {
    switch (chunkPace) {
      case 1: return 16;
      case 2: return 8;
      case 3: return 3;
      default: return 0;
    }
  }

  private GlobalOptions() {}
}
