package dev.replay.format;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import dev.replay.adapter.PlayerIdentity;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;

/**
 * Reads and writes the {@code META} chunk, which holds what is known about a file without its log.
 */
final class MetaCodec {
  private MetaCodec() {}

  static byte[] write(FileInfo info, boolean clean) {
    JsonObject o = new JsonObject();
    o.addProperty("game", info.gameVersion);
    o.addProperty("protocol", info.protocol);
    o.addProperty("created", info.createdMillis);
    o.addProperty("startTick", info.startTick);
    o.addProperty("endTick", info.endTick);
    o.addProperty("server", info.server);
    o.addProperty("entityId", info.entityId);
    JsonObject player = new JsonObject();
    player.addProperty("name", info.player.name);
    if (info.player.uuid != null) player.addProperty("uuid", info.player.uuid.toString());
    JsonObject skin = new JsonObject();
    for (Map.Entry<String, String[]> e : info.player.skin.entrySet()) {
      JsonArray value = new JsonArray();
      for (String part : e.getValue()) if (part != null) value.add(new JsonPrimitive(part));
      skin.add(e.getKey(), value);
    }
    player.add("skin", skin);
    o.add("player", player);
    JsonObject window = new JsonObject();
    window.addProperty("w", info.width);
    window.addProperty("h", info.height);
    window.addProperty("guiScale", info.guiScale);
    o.add("window", window);
    JsonObject settings = new JsonObject();
    settings.addProperty("fov", info.fovSetting);
    settings.addProperty("viewBob", info.viewBob);
    settings.addProperty("renderDistance", info.renderDistance);
    o.add("settings", settings);
    o.addProperty("clean", clean);
    return o.toString().getBytes(StandardCharsets.UTF_8);
  }

  static FileInfo read(byte[] json) throws IOException {
    JsonObject o = Json.parse(json, Format.MAX_JSON);
    FileInfo info = new FileInfo();
    info.gameVersion = Json.text(o, "game", "", 32);
    info.protocol = Json.whole(o, "protocol", 0);
    info.createdMillis = Json.big(o, "created", 0);
    info.startTick = Json.whole(o, "startTick", 0);
    info.endTick = Json.whole(o, "endTick", 0);
    info.server = Json.text(o, "server", "", 256);
    info.entityId = Json.whole(o, "entityId", 0);
    JsonObject player = Json.object(o, "player");
    PlayerIdentity who = info.player;
    who.name = Json.text(player, "name", "", 64);
    try {
      who.uuid = UUID.fromString(Json.text(player, "uuid", "", 64));
    } catch (IllegalArgumentException e) {
      who.uuid = null;
    }
    for (Map.Entry<String, com.google.gson.JsonElement> e : Json.object(player, "skin").entrySet()) {
      if (!e.getValue().isJsonArray() || who.skin.size() >= 16) continue;
      JsonArray value = e.getValue().getAsJsonArray();
      if (value.size() == 0 || !value.get(0).isJsonPrimitive()) continue;
      who.skin.put(e.getKey(), new String[] {value.get(0).getAsString(),
          value.size() > 1 && value.get(1).isJsonPrimitive() ? value.get(1).getAsString() : null});
    }
    JsonObject window = Json.object(o, "window");
    info.width = Json.whole(window, "w", 0);
    info.height = Json.whole(window, "h", 0);
    info.guiScale = Json.whole(window, "guiScale", 0);
    JsonObject settings = Json.object(o, "settings");
    info.fovSetting = (float) Json.number(settings, "fov", 70);
    info.viewBob = Json.flag(settings, "viewBob", true);
    info.renderDistance = Json.whole(settings, "renderDistance", 8);
    return info;
  }
}
