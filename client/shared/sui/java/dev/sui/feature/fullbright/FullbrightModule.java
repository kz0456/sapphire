package dev.sui.feature.fullbright;

import dev.sui.feature.FeatureModule;
import dev.sui.feature.Features;

/**
 * The on/off switch for the Fullbright mod, which draws every block and entity at full light with normal colors.
 *
 * <p>There is no key for it, only this card's switch. The Fullbright mod reads its state through reflection, so Sapphire
 * still starts without it.
 */
public final class FullbrightModule extends FeatureModule implements Features.Synced {
  public FullbrightModule() { super("Fullbright", true); }
  @Override public String category() { return "VISUALS"; }

  /**
   * The mod's two fields, or null until found. They are only looked up once, as a lookup every tick cost more than the
   * check.
   */
  private java.lang.reflect.Field enabledField, refreshField;
  private boolean missing;

  @Override
  public void sync() {
    if (missing) return;
    boolean on = enabled();
    try {
      if (enabledField == null) {
        enabledField = Class.forName("dev.fullbright.Fullbright").getField("enabled");
        refreshField = Class.forName("dev.fullbright.Fullbright$LightmapRefresh").getField("request");
      }
      // compare with the mod's own value every tick, as it reads its saved file on its first tick, after this card
      // first applied its state
      if (enabledField.getBoolean(null) == on) return;
      enabledField.setBoolean(null, on);
      refreshField.setBoolean(null, true);
    } catch (ClassNotFoundException | NoSuchFieldException notInstalled) {
      // the Fullbright mod is not installed. the installed mods never change while the game runs.
      missing = true;
    } catch (Throwable ignored) {
      // a failed read or write is tried again next tick
    }
  }
}
