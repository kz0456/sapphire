package dev.sui.feature;

import com.google.gson.JsonObject;

/**
 * Handles settings saved under an earlier name. The saved value is read under the new name when the profile has none
 * for it.
 */
public final class RenamedSettings {
  /**
   * The renamed settings of each card, as the card followed by pairs of earlier and current names.
   */
  private static final String[][] RENAMED = {
    {"Saturation", "Saturation overlay", "Saturation outline", "Hunger and saturation restored", "Food preview",
        "Potential health restored", "Healing preview"},
    {"Motion Blur", "Level", "Strength"},
  };

  private RenamedSettings() {}

  public static void apply(String card, JsonObject settings) {
    if (settings == null) return;
    for (String[] renamed : RENAMED) {
      if (!renamed[0].equals(card)) continue;
      for (int i = 1; i + 1 < renamed.length; i += 2)
        if (settings.has(renamed[i]) && !settings.has(renamed[i + 1])) settings.add(renamed[i + 1], settings.get(renamed[i]));
    }
  }
}
