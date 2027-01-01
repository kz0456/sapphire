package dev.replay.render;

import dev.replay.api.CameraPose;
import dev.replay.api.Spot;
import dev.replay.api.ViewOptions;
import dev.replay.play.PlayScene;
import dev.sapphire.replay.ReplayMods;
import dev.sapphire.replay.ReplayState;
import dev.sui.hud.AbstractHudModule;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;

/**
 * What is being drawn right now, for the drawing hooks.
 *
 * <p>Must be used from the client thread.
 */
public final class Scene {
  /**
   * The options of the picture, or null while the game draws itself and no hook may change anything.
   */
  public static ViewOptions view;

  /**
   * The camera, or null for the player's own view.
   */
  public static CameraPose pose;

  /**
   * Whether the HUD keeps its recorded number of pixels, no matter the size of the picture.
   */
  public static boolean fixedHud;

  /**
   * How many times larger than shown the picture is drawn.
   */
  public static int oversize = 1;

  private Scene() {}

  private static Map<String, Spot> spots;
  private static Map<String, float[]> places = Collections.emptyMap();

  /**
   * Tell Sapphire's HUD which boxes to show and where.
   */
  public static void arrange(ViewOptions view) {
    if (view.spots != spots) {
      spots = view.spots;
      places = new HashMap<>();
      for (Map.Entry<String, Spot> one : spots.entrySet()) {
        Spot spot = one.getValue();
        places.put(one.getKey(), new float[] {spot.anchor, spot.x, spot.y, spot.scale});
      }
    }
    ReplayMods.hide(view.hiddenMods);
    ReplayMods.arrange(view.addedMods, places);
  }

  public static boolean hides(boolean shown) {
    return view != null && !shown;
  }

  /**
   * Returns the FOV of the world, or 0 for the game's own.
   */
  public static float fov() {
    if (view == null) return 0;
    return pose != null ? pose.fov : ReplayState.active ? recorded(PlayScene.view.fov) : 0;
  }

  /**
   * Returns the FOV of the hand, or 0 for the game's own.
   *
   * <p>The FOV setting does not change this.
   */
  public static float handFov() {
    return view == null || pose != null || !ReplayState.active ? 0 : PlayScene.view.handFov;
  }

  /**
   * Apply the recorded zoom and widening to the viewer's own FOV.
   */
  private static float recorded(float fov) {
    if (view.fov == ViewOptions.Fov.RECORDED || PlayScene.fovSetting <= 0) return fov;
    return Math.min(170, fov * Minecraft.getMinecraft().gameSettings.fovSetting / PlayScene.fovSetting);
  }

  /**
   * Returns the share of the walking bob that is drawn.
   */
  public static float bob(boolean hand) {
    if (view == null || pose != null || !ReplayState.active) return 1;
    float share = hand ? PlayScene.view.handBob : PlayScene.view.bob;
    return share > 0 ? share : 1;
  }

  /**
   * Returns the distance in blocks from the eye to the camera behind the recorded player, or 0 for the game's own.
   */
  public static float orbit() {
    return view == null || pose != null || !ReplayState.active || PlayScene.view.perspective == 0 ? 0 : PlayScene.view.orbit;
  }

  /**
   * Whether the camera is inside the head of the player, where only the inside of the head would be seen.
   *
   * <p>The arguments are the place of the eye relative to the camera.
   */
  public static boolean insideHead(double x, double y, double z) {
    // freelook glides out of the head, which would be a flash of armor in a video
    float orbit = orbit();
    return orbit > 0 && orbit < 0.6F || view != null && pose != null && x * x + y * y + z * z < 0.25;
  }

  /**
   * Whether the camera of the recorded picture is turned away from the player by freelook.
   */
  public static boolean turned() {
    return view != null && pose == null && ReplayState.active
        && (PlayScene.view.yawOffset != 0 || PlayScene.view.pitchOffset != 0);
  }

  /**
   * Returns how much larger than in the recorded window the HUD is.
   */
  public static float hudScale() {
    if (fixedHud || !ReplayState.active || PlayScene.windowHeight <= 0) return oversize;
    return (float) Minecraft.getMinecraft().displayHeight / PlayScene.windowHeight;
  }

  /**
   * Returns the GUI scale of a picture shown at this height, before {@code oversize}.
   */
  public static int guiScale(ViewOptions view, int height) {
    if (view.guiScale > 0) return view.guiScale;
    int recorded = Math.max(1, PlayScene.guiScale);
    if (fixedHud || PlayScene.windowHeight <= 0) return recorded;
    return Math.max(1, Math.round((float) recorded * height / PlayScene.windowHeight));
  }

  /**
   * Returns the pixels per unit of Sapphire's HUD, or 0 for its own choice.
   *
   * <p>This is normally 2, or 4 in a window above GUI scale 4.
   */
  public static int hudPixels(boolean growing) {
    if (view == null || !ReplayState.active) return 0;
    return Math.max(1, Math.round((growing && PlayScene.guiScale > 4 ? 4 : 2) * hudScale()));
  }

  /**
   * Whether a box of Sapphire's own HUD is hidden, going by its class name.
   */
  public static boolean hidesModule(Object module) {
    if (view == null) return false;
    String name = module.getClass().getSimpleName();
    if (name.equals("ScoreboardModule")) return !view.scoreboard;
    if (name.equals("BossBarModule")) return !view.bossBar;
    return !view.sapphireHud || !view.hiddenMods.isEmpty() && view.hiddenMods.contains(((AbstractHudModule) module).name());
  }
}
