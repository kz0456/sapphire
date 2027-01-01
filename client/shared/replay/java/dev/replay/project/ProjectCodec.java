package dev.replay.project;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import dev.replay.api.CameraKey;
import dev.replay.api.CameraPose;
import dev.replay.api.Clip;
import dev.replay.api.Grade;
import dev.replay.api.PathStyle;
import dev.replay.api.Project;
import dev.replay.api.ReplayError;
import dev.replay.api.SoundGroup;
import dev.replay.api.SourceId;
import dev.replay.api.Span;
import dev.replay.api.Speed;
import dev.replay.api.Spot;
import dev.replay.api.Style;
import dev.replay.api.Title;
import dev.replay.api.ViewOptions;
import dev.replay.format.FormatException;
import dev.replay.format.Json;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads and writes a project as JSON.
 *
 * <p>A single odd value becomes its default. A project whose clips make no sense is damaged.
 */
final class ProjectCodec {
  private static final int FORMAT = 1;
  static final int MAX_BYTES = 32 << 20;
  private static final int MAX_PARTS = 100_000;

  private ProjectCodec() {}

  static byte[] write(Project p) {
    JsonObject o = new JsonObject();
    o.addProperty("format", FORMAT);
    o.addProperty("nextId", p.nextId);
    if (p.range != null) {
      o.addProperty("rangeStart", p.range.start);
      o.addProperty("rangeEnd", p.range.end);
    }
    JsonArray clips = new JsonArray();
    for (Clip clip : p.clips) clips.add(write(clip));
    o.add("clips", clips);
    JsonArray titles = new JsonArray();
    for (Title title : p.titles) titles.add(write(title));
    o.add("titles", titles);
    if (p.style != null) o.add("style", write(p.style));
    return o.toString().getBytes(StandardCharsets.UTF_8);
  }

  /**
   * The names of the parts of the picture, in the order of {@link #parts}.
   */
  private static final String[] PARTS = {"hud", "sapphireHud", "chat", "scoreboard", "bossBar", "titles", "actionBar", "hotbar",
      "crosshair", "nameTags", "particles", "hand", "screens", "cursor", "hudInFreeCamera"};

  private static boolean[] parts(ViewOptions v) {
    return new boolean[] {v.hud, v.sapphireHud, v.chat, v.scoreboard, v.bossBar, v.titles, v.actionBar, v.hotbar, v.crosshair,
        v.nameTags, v.particles, v.hand, v.screens, v.cursor, v.hudInFreeCamera};
  }

  private static JsonObject write(Style style) {
    JsonObject o = new JsonObject();
    Grade g = style.grade;
    if (g != null) {
      JsonArray colors = new JsonArray();
      for (int value : g.sliders()) colors.add(new JsonPrimitive(value));
      o.add("colors", colors);
    }
    boolean[] parts = parts(style.view);
    for (int i = 0; i < PARTS.length; i++) o.addProperty(PARTS[i], parts[i]);
    o.addProperty("ownFov", style.view.fov == ViewOptions.Fov.VIEWER);
    if (style.view.lights != null) o.addProperty("lights", style.view.lights);
    o.add("hiddenMods", names(style.view.hiddenMods));
    o.add("addedMods", names(style.view.addedMods));
    JsonObject spots = new JsonObject();
    for (Map.Entry<String, Spot> one : style.view.spots.entrySet()) {
      JsonObject spot = new JsonObject();
      spot.addProperty("anchor", one.getValue().anchor);
      spot.addProperty("x", one.getValue().x);
      spot.addProperty("y", one.getValue().y);
      spot.addProperty("scale", one.getValue().scale);
      spots.add(one.getKey(), spot);
    }
    o.add("spots", spots);
    return o;
  }

  private static JsonArray names(Iterable<String> names) {
    JsonArray out = new JsonArray();
    for (String name : names) out.add(new JsonPrimitive(name));
    return out;
  }

  private static Style style(JsonObject o) {
    Grade grade = null;
    JsonElement colors = o.get("colors");
    if (colors != null && colors.isJsonArray() && colors.getAsJsonArray().size() == 6) {
      int[] v = new int[6];
      for (int i = 0; i < 6; i++) {
        JsonElement e = colors.getAsJsonArray().get(i);
        v[i] = e.isJsonPrimitive() && e.getAsJsonPrimitive().isNumber() ? e.getAsInt() : i < 4 ? 100 : 0;
      }
      grade = new Grade(v[0], v[1], v[2], v[3], v[4], v[5], false, false);
    }
    boolean[] v = parts(ViewOptions.defaults());
    for (int i = 0; i < PARTS.length; i++) v[i] = Json.flag(o, PARTS[i], v[i]);
    Map<String, Spot> spots = new HashMap<>();
    for (Map.Entry<String, JsonElement> one : Json.object(o, "spots").entrySet()) {
      if (!one.getValue().isJsonObject()) continue;
      JsonObject spot = one.getValue().getAsJsonObject();
      spots.put(one.getKey(), new Spot(Json.whole(spot, "anchor", 0), Json.real(spot, "x", 0), Json.real(spot, "y", 0), Json.real(spot, "scale", 1)));
    }
    return new Style(grade, new ViewOptions(v[0], v[1], v[2], v[3], v[4], v[5], v[6], v[7], v[8], v[9], v[10], v[11], v[12], v[13], v[14],
        Json.flag(o, "ownFov", false) ? ViewOptions.Fov.VIEWER : ViewOptions.Fov.RECORDED, 0, strings(o.get("hiddenMods")), strings(o.get("addedMods")), spots,
        o.has("lights") ? Json.flag(o, "lights", false) : null));
  }

  private static List<String> strings(JsonElement array) {
    List<String> out = new ArrayList<>();
    if (array != null && array.isJsonArray()) for (JsonElement e : array.getAsJsonArray())
      if (e.isJsonPrimitive() && e.getAsJsonPrimitive().isString()) out.add(e.getAsString());
    return out;
  }

  private static JsonObject write(Clip c) {
    JsonObject o = new JsonObject();
    o.addProperty("id", c.id);
    o.addProperty("source", c.source.value);
    o.addProperty("sourceStart", c.sourceStart);
    o.addProperty("sourceEnd", c.sourceEnd);
    o.addProperty("start", c.start);
    o.addProperty("end", c.end);
    o.addProperty("speedNum", c.speed.num);
    o.addProperty("speedDen", c.speed.den);
    o.addProperty("fadeIn", c.fadeIn);
    o.addProperty("fadeOut", c.fadeOut);
    o.addProperty("crossfade", c.crossfade);
    o.addProperty("volume", c.volume);
    JsonObject volumes = new JsonObject();
    c.volumes.forEach((group, volume) -> volumes.addProperty(group.name(), volume));
    o.add("volumes", volumes);
    o.addProperty("path", c.path.name());
    o.addProperty("skipBlur", c.skipBlur);
    if (c.timeOfDay != null) o.addProperty("timeOfDay", c.timeOfDay);
    if (c.packs != null) {
      JsonArray packs = new JsonArray();
      for (String pack : c.packs) packs.add(new JsonPrimitive(pack));
      o.add("packs", packs);
    }
    JsonArray keys = new JsonArray();
    for (CameraKey key : c.keys) keys.add(write(key));
    o.add("keys", keys);
    return o;
  }

  private static JsonObject write(CameraKey key) {
    JsonObject o = new JsonObject();
    o.addProperty("tick", key.tick);
    o.addProperty("easing", key.easing.name());
    o.addProperty("playerView", key.playerView);
    o.addProperty("x", key.pose.x);
    o.addProperty("y", key.pose.y);
    o.addProperty("z", key.pose.z);
    o.addProperty("yaw", key.pose.yaw);
    o.addProperty("pitch", key.pose.pitch);
    o.addProperty("roll", key.pose.roll);
    o.addProperty("fov", key.pose.fov);
    return o;
  }

  private static JsonObject write(Title t) {
    JsonObject o = new JsonObject();
    o.addProperty("id", t.id);
    o.addProperty("start", t.start);
    o.addProperty("end", t.end);
    o.addProperty("text", t.text);
    o.addProperty("x", t.x);
    o.addProperty("y", t.y);
    o.addProperty("size", t.size);
    o.addProperty("argb", t.argb);
    o.addProperty("back", t.back.name());
    o.addProperty("fade", t.fade);
    return o;
  }

  static Project read(String name, byte[] json) throws IOException {
    JsonObject o = Json.parse(json, MAX_BYTES);
    int format = Json.whole(o, "format", 0);
    if (format > FORMAT) throw new FormatException(ReplayError.Code.NEWER_FORMAT, "project format " + format, format);
    if (format < FORMAT) throw damaged("no format");
    List<Clip> clips = new ArrayList<>();
    for (JsonObject clip : list(o, "clips")) clips.add(clip(clip));
    List<Title> titles = new ArrayList<>();
    for (JsonObject title : list(o, "titles")) titles.add(title(title));
    java.util.Set<Integer> ids = new java.util.HashSet<>();
    for (Clip clip : clips) if (clip.id < 0 || !ids.add(clip.id)) throw damaged("clip id " + clip.id);
    for (Title title : titles) if (title.id < 0 || !ids.add(title.id)) throw damaged("title id " + title.id);
    Project p = new Project(name, clips, titles, null, Json.whole(o, "nextId", 1),
        o.has("style") && o.get("style").isJsonObject() ? style(o.getAsJsonObject("style")) : null);
    int start = Math.max(0, Json.whole(o, "rangeStart", 0)), end = Math.min(p.duration(), Json.whole(o, "rangeEnd", 0));
    return end <= start || end - start == p.duration() ? p : p.withRange(new Span(start, end));
  }

  private static FormatException damaged(String why) {
    return new FormatException(ReplayError.Code.PROJECT_DAMAGED, why, 0);
  }

  private static List<JsonObject> list(JsonObject o, String name) throws IOException {
    JsonElement array = o.get(name);
    if (array == null || !array.isJsonArray() || array.getAsJsonArray().size() > MAX_PARTS) throw damaged("no " + name);
    List<JsonObject> list = new ArrayList<>();
    for (JsonElement e : array.getAsJsonArray()) {
      if (!e.isJsonObject()) throw damaged("in " + name);
      list.add(e.getAsJsonObject());
    }
    return list;
  }

  private static Clip clip(JsonObject o) throws IOException {
    String source = Json.text(o, "source", "", 512);
    int start = Json.whole(o, "start", -1), end = Json.whole(o, "end", -1);
    int first = Json.whole(o, "sourceStart", start), last = Json.whole(o, "sourceEnd", end);
    if (source.isEmpty() || start < 0 || end <= start || first < 0 || first > start || last < end) throw damaged("clip " + start + "-" + end);
    Map<SoundGroup, Float> volumes = new EnumMap<>(SoundGroup.class);
    JsonObject groups = Json.object(o, "volumes");
    for (SoundGroup group : SoundGroup.values()) volumes.put(group, Json.real(groups, group.name(), 1));
    List<CameraKey> keys = new ArrayList<>();
    for (JsonObject key : list(o, "keys")) keys.add(key(key));
    return new Clip(Json.whole(o, "id", -1), new SourceId(source), first, last, start, end,
        Speed.of(Json.whole(o, "speedNum", 1), Json.whole(o, "speedDen", 1)), Json.whole(o, "fadeIn", 0),
        Json.whole(o, "fadeOut", 0), Json.whole(o, "crossfade", 0), Json.real(o, "volume", 1), volumes, keys,
        one(PathStyle.class, o, "path", PathStyle.SMOOTH), Json.flag(o, "skipBlur", false),
        o.has("timeOfDay") ? (Integer) Json.whole(o, "timeOfDay", 0) : null, packs(o));
  }

  /**
   * Returns the packs of a clip, or null for the player's own.
   */
  private static List<String> packs(JsonObject o) {
    JsonElement array = o.get("packs");
    if (array == null || !array.isJsonArray()) return null;
    List<String> packs = new ArrayList<>();
    for (JsonElement e : array.getAsJsonArray())
      if (e.isJsonPrimitive() && e.getAsJsonPrimitive().isString()) packs.add(e.getAsString());
    return packs.isEmpty() && array.getAsJsonArray().size() > 0 ? null : packs;
  }

  private static CameraKey key(JsonObject o) {
    CameraPose pose = new CameraPose(Json.number(o, "x", 0), Json.number(o, "y", 0), Json.number(o, "z", 0),
        Json.real(o, "yaw", 0), Json.real(o, "pitch", 0), Json.real(o, "roll", 0), Json.real(o, "fov", 70));
    return new CameraKey(Json.whole(o, "tick", 0), pose, Json.flag(o, "playerView", false),
        one(CameraKey.Easing.class, o, "easing", CameraKey.Easing.LINEAR));
  }

  private static Title title(JsonObject o) {
    int start = Json.whole(o, "start", 0);
    return new Title(Json.whole(o, "id", -1), start, Json.whole(o, "end", start + 1), Json.text(o, "text", "", 200),
        Json.real(o, "x", 0.5F), Json.real(o, "y", 0.9F), Json.real(o, "size", 0.06F), Json.whole(o, "argb", -1),
        one(Title.Back.class, o, "back", Title.Back.NONE), Json.whole(o, "fade", 0));
  }

  private static <E extends Enum<E>> E one(Class<E> type, JsonObject o, String name, E otherwise) {
    try {
      return Enum.valueOf(type, Json.text(o, name, "", 64));
    } catch (IllegalArgumentException e) {
      return otherwise;
    }
  }
}
