package dev.sui.config;

import dev.sui.Sui;
import java.io.File;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.GameSettings;
import org.lwjgl.opengl.Display;

/**
 * Sapphire's optimal video settings.
 *
 * <p>A new player gets them once when {@link Defaults#OPTIMAL_PRESET_AT_FIRST_LAUNCH} is on, and "Reset video settings"
 * puts them back. FOV, GUI scale, brightness, view bobbing, mipmaps, liquid fog, sky, weather, keys and the HUD are
 * left alone.
 */
public final class OptimalPreset {
  /**
   * The only particles left on: hits (crit, sharpness) and potion effects.
   */
  private static final List<String> KEEP = Arrays.asList("crit", "magicCrit", "spell", "instantSpell", "mobSpell", "mobSpellAmbient");

  private static Boolean hadConfig;
  private static boolean decided;

  private OptimalPreset() {}

  private static File configFile() {
    return new File(Minecraft.getMinecraft().mcDataDir, "config/sui.json");
  }

  /**
   * Notes whether this game folder already had Sapphire settings.
   *
   * <p>Must be called before the game starts loading. Only the first call counts.
   */
  public static void noticeConfig() {
    if (hadConfig != null) return;
    try {
      // settings saved under an old file name count as the player's own
      LegacyNames.migrate(Minecraft.getMinecraft().mcDataDir);
      hadConfig = configFile().isFile();
    } catch (Throwable error) {
      hadConfig = Boolean.TRUE;
      Sui.reportOnce("optimal settings", error);
    }
  }

  /**
   * Applies the preset once for a new player.
   *
   * <p>Invoked once the game has started, and again on the first tick in case that hook did not run.
   */
  public static void firstLaunch() {
    if (decided) return;
    noticeConfig();
    decided = true;
    if (hadConfig || !Defaults.OPTIMAL_PRESET_AT_FIRST_LAUNCH) return;
    try {
      apply();
      System.out.println("[SUI] new player: optimal video settings applied");
    } catch (Throwable error) {
      Sui.reportOnce("optimal settings", error);
    }
  }

  /**
   * Applies the preset, saves options.txt and sui.json, and rebuilds the world when one is loaded.
   */
  public static void apply() {
    Minecraft mc = Minecraft.getMinecraft();
    GameSettings g = mc.gameSettings;
    if (g == null) return;
    boolean rebuild = g.fancyGraphics || g.ambientOcclusion != 0 || g.renderDistanceChunks != 8 || GlobalOptions.leavesMode != 0;

    g.particleSetting = 0;
    for (String[] particle : AnimationOptions.PARTICLES) GlobalOptions.animationEnabled(AnimationOptions.particleKey(particle[0]), KEEP.contains(particle[0]));
    GlobalOptions.animationEnabled("item_block_break", false);
    GlobalOptions.animationEnabled("void_particles", false);
    GlobalOptions.animationEnabled("redstone_dust", false);
    // distance fog is off, but fog in water and lava stays
    GlobalOptions.animationEnabled("terrain_fog", false);
    GlobalOptions.fewerAmbientEffects = true;
    GlobalOptions.particleCollisions = false;

    g.fancyGraphics = false;
    g.ambientOcclusion = 0;
    g.clouds = false;
    g.renderDistanceChunks = 8;
    GlobalOptions.entityShadows = false;
    g.limitFramerate = FrameRateLimit.UNLIMITED;
    GlobalOptions.leavesMode = 0;
    g.enableVsync = false;
    try {
      Display.setVSyncEnabled(false);
    } catch (Throwable noWindowYet) {
      // the window reads the saved option when it is created
    }

    g.saveOptions();
    if (rebuild && mc.theWorld != null && mc.renderGlobal != null) mc.renderGlobal.loadRenderers();
    if (Sui.config() != null && Sui.hud() != null) Sui.config().save(Sui.hud());
  }
}
