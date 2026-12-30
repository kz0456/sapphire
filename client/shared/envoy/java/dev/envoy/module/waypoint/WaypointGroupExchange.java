package dev.envoy.module.waypoint;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import dev.envoy.EnvoySettings;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * The JSON format shared by files of waypoint groups and the clipboard.
 */
final class WaypointGroupExchange {
    static final int MAX_LENGTH = 2 * 1024 * 1024;
    private static final String PIN = "PI_MAP_PIN_SOLID";

    static final class Bundle {
        final LocalWaypoints.Group group;
        final String server;
        final List<Member> members = new ArrayList<Member>();

        Bundle(LocalWaypoints.Group group, String server) {
            this.group = group;
            this.server = server;
        }
    }

    static final class Member {
        final LocalWaypoints.Waypoint point;
        final String server;

        Member(LocalWaypoints.Waypoint point, String server) {
            this.point = point;
            this.server = server;
        }
    }

    static String write(Bundle bundle) {
        LocalWaypoints.Group group = bundle.group;
        JsonObject card = new JsonObject();
        card.addProperty("id", group.id);
        card.addProperty("name", group.name);
        card.addProperty("server", bundle.server);
        if (group.world != null) card.addProperty("world", group.world);
        card.addProperty("visible", group.visible);
        card.addProperty("isDefault", false);
        card.addProperty("renderOptionsOverrideMembers", group.appearance != null);
        card.add("renderConfig", render(group.appearance, null));
        JsonObject waypoints = new JsonObject();
        for (Member member : bundle.members) {
            LocalWaypoints.Waypoint point = member.point;
            JsonObject server = bucket(waypoints, member.server);
            JsonObject world = bucket(server, point.world == null ? "" : point.world);
            JsonObject location = new JsonObject();
            location.addProperty("x", point.x);
            location.addProperty("y", point.y);
            location.addProperty("z", point.z);
            JsonObject waypoint = new JsonObject();
            waypoint.addProperty("id", point.id);
            waypoint.addProperty("name", point.name);
            waypoint.addProperty("type", point.kind() == LocalWaypoints.Kind.PERSONAL
                ? "standard" : point.kind().name().toLowerCase(Locale.ROOT));
            waypoint.addProperty("groupId", group.id);
            waypoint.addProperty("addedAtMs", point.createdTime);
            waypoint.addProperty("visible", point.visible);
            waypoint.addProperty("dimension", point.dimension);
            waypoint.add("location", location);
            waypoint.add("renderConfig", render(point.appearance, point.colorArgb));
            world.add(point.id, waypoint);
        }
        card.add("waypoints", waypoints);
        JsonObject groups = new JsonObject();
        groups.add(group.id, card);
        JsonObject document = new JsonObject();
        document.add("groups", groups);
        return document.toString();
    }

    static List<Bundle> read(String text, int fallbackDimension) {
        if (text == null || text.length() > MAX_LENGTH) throw invalid();
        checkDepth(text);
        JsonObject root = object(new JsonParser().parse(text));
        JsonObject groups = child(root, "groups");
        if (groups == null) throw invalid();
        List<Bundle> bundles = new ArrayList<Bundle>();
        for (Map.Entry<String, JsonElement> entry : groups.entrySet()) {
            JsonObject card = object(entry.getValue());
            JsonObject data = child(card, "group");
            if (data == null) data = card;
            if ("server".equals(string(data, "type", "")) || flag(data, "handledByServer", false)) continue;
            LocalWaypoints.Group group = new LocalWaypoints.Group();
            group.id = id(string(data, "id", entry.getKey()));
            group.name = string(data, "name", "").trim();
            if (group.name.isEmpty()) group.name = "Waypoint group";
            if (group.name.length() > 64) group.name = group.name.substring(0, 64);
            group.world = string(data, "world", "");
            group.visible = flag(data, "visible", true);
            if (flag(data, "renderOptionsOverrideMembers", false)) group.appearance = appearance(child(data, "renderConfig"));
            Bundle bundle = new Bundle(group, string(data, "server", ""));
            JsonObject servers = child(card, "waypoints");
            if (servers != null) readMembers(bundle, servers, fallbackDimension);
            bundles.add(bundle);
        }
        return bundles;
    }

    private static void readMembers(Bundle bundle, JsonObject servers, int fallbackDimension) {
        for (Map.Entry<String, JsonElement> server : servers.entrySet()) {
            for (Map.Entry<String, JsonElement> world : object(server.getValue()).entrySet()) {
                for (Map.Entry<String, JsonElement> member : object(world.getValue()).entrySet()) {
                    JsonObject point = object(member.getValue());
                    String type = string(point, "type", flag(point, "isDeathWaypoint", false) ? "death" : "standard");
                    if ("server".equals(type) || flag(point, "isSkyBlockWaypoint", false)) continue;
                    String id = point.has("id") ? id(string(point, "id", "")) : legacyId(bundle, server.getKey(), world.getKey(), member.getKey());
                    String name = string(point, "name", member.getKey());
                    int dimension = point.has("dimension") ? point.get("dimension").getAsInt() : -999;
                    if (dimension == -999) dimension = fallbackDimension;
                    JsonObject position = child(point, "location");
                    if (position == null) throw invalid();
                    JsonObject render = child(point, "renderConfig");
                    int color = color(render);
                    LocalWaypoints.Kind kind = "death".equals(type) ? LocalWaypoints.Kind.DEATH
                        : "quick".equals(type) ? LocalWaypoints.Kind.QUICK : LocalWaypoints.Kind.PERSONAL;
                    long added = point.has("addedAtMs") ? point.get("addedAtMs").getAsLong() : 0L;
                    LocalWaypoints.Waypoint waypoint = new LocalWaypoints.Waypoint(id, name, block(position, "x"),
                        block(position, "y"), block(position, "z"), color, flag(point, "visible", true), dimension, added, kind);
                    waypoint.world = world.getKey();
                    waypoint.appearance = flag(render, "sapphireUseModuleAppearance", false) ? null : appearance(render);
                    bundle.members.add(new Member(waypoint, server.getKey()));
                }
            }
        }
    }

    private static JsonObject render(WaypointAppearance style, Integer color) {
        JsonObject render = new JsonObject();
        render.addProperty("showBeam", style == null ? EnvoySettings.waypointBeam : style.beam);
        render.addProperty("highlightBlock", false);
        render.addProperty("showText", style == null ? EnvoySettings.waypointName : style.name);
        render.addProperty("showDistance", style == null ? EnvoySettings.waypointDistance : style.distance);
        render.addProperty("icon", style != null && style.exchangeIcon != null ? style.exchangeIcon : PIN);
        if (style != null && !style.icon) render.addProperty("sapphireShowIcon", false);
        if (style == null) render.addProperty("sapphireUseModuleAppearance", true);
        if (color == null && style != null) color = style.colorArgb;
        if (color != null) render.addProperty("color", color);
        return render;
    }

    private static WaypointAppearance appearance(JsonObject render) {
        WaypointAppearance style = new WaypointAppearance();
        style.beam = flag(render, "showBeam", true);
        style.name = flag(render, "showText", true);
        style.distance = flag(render, "showDistance", true);
        style.icon = flag(render, "sapphireShowIcon", true);
        String icon = string(render, "icon", "");
        style.exchangeIcon = icon.matches("[A-Z][A-Z0-9_]*") ? icon : null;
        if (render != null && render.has("color")) style.colorArgb = color(render);
        return style;
    }

    private static int color(JsonObject render) {
        JsonElement encoded = render == null ? null : render.get("color");
        JsonObject description = encoded != null && encoded.isJsonObject() ? encoded.getAsJsonObject() : null;
        if (description != null) encoded = description.get("value");
        if (encoded == null || !encoded.isJsonPrimitive()) return 0xFFFFFFFF;
        JsonPrimitive primitive = encoded.getAsJsonPrimitive();
        if (primitive.isNumber()) return primitive.getAsInt();
        String hex = primitive.getAsString();
        if (hex.startsWith("#")) hex = hex.substring(1);
        if (hex.length() != 6 && hex.length() != 8) return 0xFFFFFFFF;
        int rgba = (int) Long.parseLong(hex, 16);
        return hex.length() == 6 ? 0xFF000000 | rgba : Integer.rotateRight(rgba, 8);
    }

    private static int block(JsonObject location, String axis) {
        double coordinate = location.get(axis).getAsDouble();
        if (!Double.isFinite(coordinate) || coordinate < Integer.MIN_VALUE || coordinate > Integer.MAX_VALUE) throw invalid();
        return (int) Math.floor(coordinate);
    }

    private static String id(String value) {
        return UUID.fromString(value).toString();
    }

    private static String legacyId(Bundle bundle, String server, String world, String name) {
        String key = bundle.group.id + "\0" + server + "\0" + world + "\0" + name;
        return UUID.nameUUIDFromBytes(key.getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
    }

    private static JsonObject bucket(JsonObject parent, String key) {
        JsonObject existing = child(parent, key);
        if (existing != null) return existing;
        JsonObject created = new JsonObject();
        parent.add(key, created);
        return created;
    }

    private static JsonObject object(JsonElement value) {
        if (value == null || !value.isJsonObject()) throw invalid();
        return value.getAsJsonObject();
    }

    private static JsonObject child(JsonObject parent, String key) {
        return parent == null || !parent.has(key) ? null : object(parent.get(key));
    }

    private static String string(JsonObject parent, String key, String fallback) {
        JsonElement value = parent == null ? null : parent.get(key);
        return value != null && value.isJsonPrimitive() ? value.getAsString() : fallback;
    }

    private static boolean flag(JsonObject parent, String key, boolean fallback) {
        JsonElement value = parent == null ? null : parent.get(key);
        return value != null && value.isJsonPrimitive() ? value.getAsBoolean() : fallback;
    }

    private static void checkDepth(String text) {
        boolean quoted = false;
        int depth = 0;
        for (int index = 0; index < text.length(); index++) {
            char ch = text.charAt(index);
            if (ch == '\\' && quoted) index++;
            else if (ch == '"') quoted = !quoted;
            else if (!quoted && (ch == '[' || ch == '{')) {
                if (++depth > 16) throw invalid();
            } else if (!quoted && (ch == ']' || ch == '}')) depth--;
        }
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Invalid waypoint group data");
    }

    private WaypointGroupExchange() {}
}
