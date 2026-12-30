package dev.sui.server;

import java.lang.reflect.Method;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Reads the server's restrictions from Envoy by reflection.
 *
 * <p>This is optional, and nothing is restricted if it fails.
 */
public final class ServerRulesBridge {
    private static final String TYPE = "dev.envoy.rules.ServerRules";
    private static final Class<?>[] NO_TYPES = new Class<?>[0];
    private static final Object[] NO_ARGS = new Object[0];
    private ServerRulesBridge() { }

    private static volatile long cachedVersion = -1;
    private static volatile Set<String> disabled = Collections.emptySet();
    private static volatile Map<String, Boolean> enabledOverrides = Collections.emptyMap();
    private static volatile Map<?, ?> optionOverrides = Collections.emptyMap();
    private static volatile boolean relay;
    private static volatile boolean nametagDistanceOverridden;
    private static final Map<String, String[]> ALIASES = new HashMap<String, String[]>();
    static {
        // the normalized name of a Sapphire module, and the IDs the server APIs of other clients (Badlion, Apollo) use
        // for the same mod
        alias("freelook", "perspective", "freelook");
        alias("zoom", "zoom", "polyzoom");
        alias("motionblur", "motionblur");
        alias("clips", "replaymod", "replay", "replays", "freecam", "instantreplay");
        alias("togglesprint", "togglesprint", "sprint", "alwayssprint", "togglesneak", "sneak");
        alias("nickhider", "nickhider", "nick");
        alias("tablist", "tablist", "tab");
        alias("potionstatus", "potioneffects", "potionstatus", "effects");
        alias("armourstatus", "armorstatus", "armourstatus", "armor");
        alias("potioncounter", "potioncounter", "potcounter");
        alias("coordinates", "coords", "coordinates", "xyz", "position");
        alias("cps", "cps", "cpscounter", "clickspersecond");
        alias("fps", "fps", "fpsdisplay");
        alias("direction", "direction", "compass");
        alias("pearlcooldown", "pearlcooldown", "enderpearlcooldown");
        alias("servertnttimer", "tnttimer", "tntcountdown");
        alias("fovchanger", "fovchanger", "fov", "fovmodifier");
        alias("hitboxes", "hitboxes", "hitbox", "polyhitbox");
        alias("crosshair", "crosshair", "polycrosshair");
        alias("oldanimations", "animations", "oldanimations", "1.7animations");
        alias("combat17feel", "animations", "legacycombat", "oldcombat");
        alias("blockoverlay", "blockoverlay", "blockhighlight");
        alias("waypoints", "waypoints", "waypoint");
        alias("teamview", "teamview", "teammates");
        alias("nametags", "nametags", "nametag");
        alias("fullbright", "fullbright", "gamma", "brightness");
        alias("chatmacros", "autotext", "macros", "chatmacros");
        alias("timechanger", "timechanger", "time", "polytime");
        alias("damagetint", "damagetint", "hurtcolor");
        alias("betterhurtcam", "hurtcam", "betterhurtcam");
        alias("soundtweaks", "soundtweaks", "sounds");
        alias("keystrokes", "keystrokes", "keystroke");
        alias("bossbars", "bossbar", "bossbars");
        alias("beams", "beams", "beam");
        alias("holograms", "holograms", "hologram");
        alias("worldborder", "worldborder", "border");
        alias("autoreconnect", "autoreconnect", "reconnect");
    }

    private static void alias(String sapphireModule, String... ids) { ALIASES.put(sapphireModule, ids); }

    private static String norm(String text) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = Character.toLowerCase(text.charAt(i));
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')) out.append(c);
        }
        return out.toString();
    }

    /**
     * Read which mods the server disabled if its rules changed.
     *
     * <p>Called once per tick, and cheap otherwise.
     */
    public static void refresh() {
        long version = version();
        if (version == cachedVersion) return;
        Object value = call("disabledMods", new Class<?>[0]);
        Set<String> next = new HashSet<String>();
        if (value instanceof Set) for (Object o : (Set<?>) value) if (o != null) next.add(String.valueOf(o));
        disabled = next;
        Object overrides = call("enabledMods", new Class<?>[0]);
        Map<String, Boolean> nextOverrides = new HashMap<String, Boolean>();
        if (overrides instanceof Map) {
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) overrides).entrySet()) {
                if (entry.getKey() instanceof String && entry.getValue() instanceof Boolean) {
                    nextOverrides.put((String) entry.getKey(), (Boolean) entry.getValue());
                }
            }
        }
        enabledOverrides = nextOverrides;
        relay = Boolean.TRUE.equals(call("relayActive", new Class<?>[0]));
        Object options = call("relayModOptions", new Class<?>[0]);
        optionOverrides = options instanceof Map ? (Map<?, ?>) options : Collections.emptyMap();
        nametagDistanceOverridden = Boolean.TRUE.equals(call("relayNametagDistanceOverridden", new Class<?>[0]));
        cachedVersion = version;
    }

    public static long cachedVersion() { return cachedVersion; }

    public static Boolean moduleEnabledOverride(String moduleName) {
        Map<String, Boolean> values = enabledOverrides;
        if (values.isEmpty() || moduleName == null) return null;
        String key = norm(moduleName);
        // a server can forbid recording, but never start it
        if (key.equals("clips")) return null;
        if (values.containsKey(key)) return values.get(key);
        String canonical = RelayReportSource.moduleKey(moduleName);
        if (canonical != null) {
            Boolean value = values.get(norm(canonical));
            if (value != null) return value;
        }
        String[] aliases = ALIASES.get(key);
        if (aliases != null) for (String alias : aliases) {
            Boolean value = values.get(norm(alias));
            if (value != null) return value;
        }
        return null;
    }

    /**
     * Whether the server disabled the mod that matches this module, either by the same name or one of its known
     * aliases.
     */
    public static boolean moduleBlocked(String moduleName) {
        Set<String> ids = disabled;
        if (ids.isEmpty() || moduleName == null) return false;
        String key = norm(moduleName);
        if (ids.contains(key)) return true;
        String canonical = relay ? RelayReportSource.moduleKey(moduleName) : null;
        if (canonical != null && ids.contains(norm(canonical))) return true;
        String[] aliases = ALIASES.get(key);
        if (aliases != null) for (String id : aliases) if (ids.contains(norm(id))) return true;
        return false;
    }

    static Boolean booleanOption(String key) {
        Object value = optionOverrides.get(key);
        return value instanceof Boolean ? (Boolean) value : null;
    }

    static Float numericOption(String key, float min, float max) {
        Object value = optionOverrides.get(key);
        if (!(value instanceof Number)) return null;
        float number = ((Number) value).floatValue();
        return Float.isFinite(number) ? Math.min(max, Math.max(min, number)) : null;
    }

    public static boolean nametagDistanceOverridden() { return nametagDistanceOverridden; }
    public static boolean isRelayServer(String address) {
        return Boolean.TRUE.equals(call("isRelayServer", new Class<?>[] {String.class}, address));
    }

    /**
     * Returns the session, checking the connection without a cache.
     *
     * <p>There is only one in a joined and eligible world.
     */
    public static Object tempoSession() { return call("tempoSession", NO_TYPES, NO_ARGS); }
    public static void relaySettingsChanged() { call("relaySettingsChanged", NO_TYPES, NO_ARGS); }
    public static boolean competitiveGame() { Object v = call("competitiveGame", new Class<?>[0]); return Boolean.TRUE.equals(v); }
    public static boolean modDisabled(String id) { Object v = call("modDisabled", new Class<?>[] {String.class}, id); return v instanceof Boolean && (Boolean)v; }
    public static boolean macrosBlocked(String text) { Object v = call("macrosBlocked", new Class<?>[] {String.class}, text); return v instanceof Boolean && (Boolean)v; }
    public static String macroBlockReason() { Object v = call("macroBlockReason", new Class<?>[0]); return v instanceof String ? (String)v : ""; }
    @SuppressWarnings("unchecked") public static List<String> summary() { Object v = call("summary", new Class<?>[0]); return v instanceof List ? (List<String>)v : Collections.<String>emptyList(); }
    public static long version() { Object v = call("version", new Class<?>[0]); return v instanceof Number ? ((Number)v).longValue() : 0L; }

    /**
     * The methods of Envoy that were found.
     *
     * <p>Each name has one signature here, and looking one up costs more than calling it.
     */
    private static final Map<String, Method> METHODS = new java.util.concurrent.ConcurrentHashMap<String, Method>();

    private static Object call(String name, Class<?>[] parameters, Object... args) {
        try {
            Method method = METHODS.get(name);
            if (method == null) {
                method = Class.forName(TYPE).getMethod(name, parameters);
                METHODS.put(name, method);
            }
            return method.invoke(null, args);
        }
        catch (Throwable ignored) { return null; }
    }
}
