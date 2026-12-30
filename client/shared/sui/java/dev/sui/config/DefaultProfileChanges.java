package dev.sui.config;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.Map;
import java.util.Objects;

/**
 * Saves the built-in profile as overrides, so that it can be applied over the defaults of either client.
 */
final class DefaultProfileChanges {
  private DefaultProfileChanges() {}

  static JsonObject between(JsonObject factory, JsonObject state) {
    JsonObject out = new JsonObject();
    out.add("version", state.get("version"));
    out.addProperty("overridesOnly", true);
    out.add("options", changed(factory.getAsJsonObject("options"), state.getAsJsonObject("options")));
    out.add("hudStyle", changed(factory.getAsJsonObject("hudStyle"), state.getAsJsonObject("hudStyle")));

    JsonObject modules = new JsonObject();
    JsonObject factoryModules = factory.getAsJsonObject("modules");
    for (Map.Entry<String, JsonElement> entry : state.getAsJsonObject("modules").entrySet()) {
      String name = entry.getKey();
      JsonObject current = entry.getValue().getAsJsonObject();
      JsonObject defaults = factoryModules.getAsJsonObject(name);
      if (defaults == null) {
        modules.add(name, current);
        continue;
      }
      JsonObject card = changed(defaults, current);
      card.remove("settings");
      // the offset only has meaning with the anchor it was measured from
      if (card.has("anchor") || card.has("x") || card.has("y")) {
        card.add("anchor", current.get("anchor"));
        card.add("x", current.get("x"));
        card.add("y", current.get("y"));
      }
      JsonObject settings = changed(defaults.getAsJsonObject("settings"), current.getAsJsonObject("settings"));
      if (!settings.entrySet().isEmpty()) card.add("settings", settings);
      if (!card.entrySet().isEmpty()) modules.add(name, card);
    }
    out.add("modules", modules);
    return out;
  }

  private static JsonObject changed(JsonObject defaults, JsonObject current) {
    JsonObject changes = new JsonObject();
    for (Map.Entry<String, JsonElement> entry : current.entrySet())
      if (!Objects.equals(defaults.get(entry.getKey()), entry.getValue())) changes.add(entry.getKey(), entry.getValue());
    return changes;
  }
}
