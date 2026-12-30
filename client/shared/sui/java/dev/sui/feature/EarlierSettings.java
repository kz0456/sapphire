package dev.sui.feature;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.sui.hud.Setting;
import java.util.Map;

/**
 * Provides values for settings that used to be implicit in older saved profiles.
 */
public final class EarlierSettings {
  private static final JsonObject values = new JsonObject();

  private EarlierSettings() {}

  public static <T> void keep(String card, Setting<T> setting, T before) {
    if (!values.has(card)) values.add(card, new JsonObject());
    JsonObject settings = values.getAsJsonObject(card);
    if (before instanceof Boolean) settings.addProperty(setting.name(), (Boolean) before);
    else if (before instanceof Number) settings.addProperty(setting.name(), (Number) before);
    else settings.addProperty(setting.name(), (String) before);
  }

  public static void migrate(JsonObject modules) {
    for (Map.Entry<String, JsonElement> card : values.entrySet()) {
      JsonObject entry = modules.getAsJsonObject(card.getKey());
      if (entry == null) continue;
      JsonObject settings = entry.getAsJsonObject("settings");
      if (settings == null) continue;
      for (Map.Entry<String, JsonElement> prior : card.getValue().getAsJsonObject().entrySet()) {
        if (!settings.has(prior.getKey())) settings.add(prior.getKey(), prior.getValue());
      }
    }
  }
}
