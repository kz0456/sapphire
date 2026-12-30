package dev.sui.feature.crashguard;

import dev.sui.feature.FeatureModule;
import dev.sui.feature.Features;
import dev.sui.hud.Setting;

/**
 * Opens a recovery screen when an error happens during play, instead of closing the game.
 *
 * <p>Shown on the GENERAL settings tab. The catching itself is in {@link CrashRecovery}, while this class holds the
 * switches and limits.
 */
public final class CrashGuardModule extends FeatureModule {

  static final String SITE_SAPPHIRE = "sapphireclient.com";

  private final Setting.Toggle survive = add(new Setting.Toggle("Survive crashes in game", true,
      "Show a recovery screen instead of closing when something breaks mid-game"));
  private final Setting.Slider leaveFrom = add(new Setting.Slider("Leave the world from crash no.", 1, 1, 20, 1,
      "From this crash of the session on, the world is closed first; 1 = always. Out of memory and singleplayer crashes always close it"));
  private final Setting.Slider giveUpAt = add(new Setting.Slider("Give up at crash no.", 5, 1, 20, 1,
      "This crash of the session closes the game the normal way; so do several crashes within seconds"));

  public CrashGuardModule() {
    super("CrashPatch", true);
  }

  @Override
  public String category() {
    return "UTILITY";
  }

  /**
   * Returns the module, regardless of whether it is enabled. The crash path runs outside the normal tick.
   */
  public static CrashGuardModule instance() {
    return Features.get(CrashGuardModule.class);
  }

  /**
   * Whether crashes are currently caught.
   */
  boolean catching() {
    return enabled() && survive.get();
  }

  int leaveFromCrash() {
    return Math.round(leaveFrom.get());
  }

  int giveUpAtCrash() {
    return Math.round(giveUpAt.get());
  }

  String pasteSite() {
    return SITE_SAPPHIRE;
  }
}
