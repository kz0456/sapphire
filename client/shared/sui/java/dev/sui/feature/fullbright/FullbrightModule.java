package dev.sui.feature.fullbright;

import dev.sui.feature.FeatureModule;
import dev.sui.feature.Features;
import dev.sui.hud.Setting;

/**
 * The Lighting card, which draws everything at full light or lets torches and fire light up what is near them.
 *
 * <p>The Fullbright mod does both and reads its state through reflection, so Sapphire still starts without it. The card
 * keeps the name it had with one option, as saved settings and servers know it by that.
 */
public final class FullbrightModule extends FeatureModule implements Features.Synced {
  private final Setting.Toggle full = add(new Setting.Toggle("Full bright", true, "Everything is as bright as in daylight"));
  private final Setting.Toggle dynamic = add(new Setting.Toggle("Dynamic lights", false,
      "Held and dropped torches, lava buckets and anything on fire light up what is near them"));

  public FullbrightModule() { super("Fullbright", true); }

  @Override public String category() { return "VISUALS"; }

  @Override public String searchWords() { return "fullbright gamma brightness night dark dynamic lighting torch held light"; }

  public boolean bright() { return enabled() && full.get(); }

  /**
   * The mod's fields, or null until found. They are only looked up once, as a lookup every tick cost more than the check.
   */
  private java.lang.reflect.Field enabledField, refreshField, dynamicField;
  private boolean missing;

  @Override
  public void sync() {
    if (missing) return;
    boolean on = bright();
    try {
      if (enabledField == null) {
        dynamicField = Class.forName("dev.fullbright.DynamicLights").getField("enabled");
        refreshField = Class.forName("dev.fullbright.Fullbright$LightmapRefresh").getField("request");
        enabledField = Class.forName("dev.fullbright.Fullbright").getField("enabled");
      }
      dynamicField.setBoolean(null, enabled() && dynamic.get() && !on);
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
