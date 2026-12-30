package dev.envoy.rules;

import dev.sapphire.text.T;
import com.google.protobuf.ListValue;
import com.google.protobuf.Struct;
import com.google.protobuf.Value;
import dev.envoy.relay.RelayRules;
import dev.envoy.relay.RelayServices;
import dev.envoy.relay.RelayLink;
import dev.envoy.net.RelayScope;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The restrictions sent by the current server. This is thread-safe.
 */
public final class ServerRules {
    private static final Map<String, Boolean> BEACON_DISABLED = new LinkedHashMap<String, Boolean>();
    private static final Set<String> BEACON_LIMITED = new LinkedHashSet<String>();
    private static final Map<String, Vesper> VESPER = new LinkedHashMap<String, Vesper>();
    private static List<String> whitelist = Collections.emptyList();
    private static boolean autoTextSeen;
    private static boolean autoTextDisabled;
    private static long revision;

    private ServerRules() { }

    public static synchronized void reset() {
        if (BEACON_DISABLED.isEmpty() && BEACON_LIMITED.isEmpty() && VESPER.isEmpty() && !autoTextSeen) return;
        BEACON_DISABLED.clear(); BEACON_LIMITED.clear(); VESPER.clear(); whitelist = Collections.emptyList();
        autoTextSeen = false; autoTextDisabled = false; revision++;
    }

    static synchronized void updateBeacon(Map<String, Boolean> disabled, Set<String> limited, boolean seenAutoText,
                                            boolean disabledAutoText, List<String> commands) {
        Map<String, Boolean> copy = new LinkedHashMap<String, Boolean>(disabled);
        List<String> list = Collections.unmodifiableList(new ArrayList<String>(commands));
        if (BEACON_DISABLED.equals(copy) && BEACON_LIMITED.equals(limited) && autoTextSeen == seenAutoText && autoTextDisabled == disabledAutoText
                && whitelist.equals(list)) return;
        BEACON_DISABLED.clear(); BEACON_DISABLED.putAll(copy);
        BEACON_LIMITED.clear(); BEACON_LIMITED.addAll(limited);
        autoTextSeen = seenAutoText; autoTextDisabled = disabledAutoText; whitelist = list; revision++;
    }

    public static synchronized void updateVesper(String module, boolean enable, Map<String, Value> properties) {
        String id = lower(module);
        Vesper next = new Vesper(enable, new LinkedHashMap<String, Value>(properties));
        if (next.equals(VESPER.get(id))) return;
        VESPER.put(id, next); revision++;
    }

    public static synchronized void resetVesper() {
        if (VESPER.isEmpty()) return;
        VESPER.clear(); revision++;
    }

    /**
     * Apply an update from Apollo, which only contains the changed keys.
     *
     * <p>A value of null resets a key to its default.
     */
    public static synchronized void patchVesper(String module, boolean enable, Map<String, Value> properties) {
        String id = lower(module);
        if (id.isEmpty()) return;
        Vesper previous = VESPER.get(id);
        if (!enable) {
            if (VESPER.remove(id) != null) revision++;
            return;
        }
        Map<String, Value> merged = new LinkedHashMap<String, Value>();
        if (previous != null) merged.putAll(previous.properties);
        for (Map.Entry<String, Value> entry : properties.entrySet()) {
            Value value = entry.getValue();
            if (value == null || value.getKindCase() == Value.KindCase.NULL_VALUE) merged.remove(entry.getKey());
            else merged.put(entry.getKey(), value);
        }
        Vesper next = new Vesper(true, merged);
        if (next.equals(previous)) return;
        VESPER.put(id, next);
        revision++;
    }

    /**
     * Returns only the letters and digits in lower case.
     *
     * <p>This way, "Armor Status", "armor_status" and "ArmorStatus" are the same mod.
     */
    static String norm(String text) {
        if (text == null) return "";
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = Character.toLowerCase(text.charAt(i));
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')) out.append(c);
        }
        return out.toString();
    }

    /**
     * Returns the normalized ID of every mod the server has switched off.
     *
     * <p>These are the disabled mods of Badlion and those with "<mod>.enabled" set to false in Apollo.
     */
    public static synchronized Set<String> disabledMods() {
        Set<String> out = new LinkedHashSet<String>();
        for (Map.Entry<String, Boolean> e : BEACON_DISABLED.entrySet()) if (Boolean.TRUE.equals(e.getValue())) out.add(norm(e.getKey()));
        Vesper settings = VESPER.get("mod_setting");
        if (settings != null) {
            for (Map.Entry<String, Value> e : settings.properties.entrySet()) {
                String key = e.getKey();
                Boolean value = bool(e.getValue());
                if (!Boolean.FALSE.equals(value)) continue;
                if (key.endsWith(".enabled")) key = key.substring(0, key.length() - ".enabled".length());
                // this is another setting of a mod, not the mod itself
                else if (key.indexOf('.') >= 0) continue;
                out.add(norm(key));
            }
        }
        out.remove("");
        if (RelayRules.active()) {
            if (out.contains("lighting") || RelayRules.flag("override-brightness")
                    || Boolean.FALSE.equals(vesperValue("mod_setting", "lighting.full-bright"))) out.add("fullbright");
            if (out.contains("autotexthotkey")) out.add("chatmacros");
        }
        return out;
    }

    public static synchronized Map<String, Boolean> enabledMods() {
        if (!RelayRules.active()) return Collections.emptyMap();
        Vesper settings = VESPER.get("mod_setting");
        if (settings == null || !settings.enable) return Collections.emptyMap();
        Map<String, Boolean> result = new LinkedHashMap<String, Boolean>();
        for (Map.Entry<String, Value> entry : settings.properties.entrySet()) {
            String key = entry.getKey();
            if (key.endsWith(".enabled")) key = key.substring(0, key.length() - ".enabled".length());
            else if (key.indexOf('.') >= 0) continue;
            Boolean value = bool(entry.getValue());
            if (value != null && !norm(key).isEmpty()) result.put(norm(key), value);
        }
        Boolean fullbright = bool(settings.properties.get("lighting.full-bright"));
        if (fullbright != null) result.put("fullbright", fullbright);
        return Collections.unmodifiableMap(result);
    }

    public static boolean relayActive() {
        return RelayRules.active();
    }

    public static Object tempoSession() {
        return RelayServices.tempoSession();
    }

    public static void relaySettingsChanged() {
        if (RelayRules.active() && tempoSession() != null) RelayLink.get().settingsChanged();
    }

    public static boolean isRelayServer(String address) {
        return RelayScope.matches(address);
    }

    public static boolean relayNametagDistanceOverridden() {
        return RelayRules.flag("override-nametag-render-distance");
    }

    public static synchronized Map<String, Object> relayModOptions() {
        Vesper settings = VESPER.get("mod_setting");
        if (!RelayRules.active() || settings == null || !settings.enable) return Collections.emptyMap();
        Map<String, Object> options = new LinkedHashMap<>();
        for (Map.Entry<String, Value> entry : settings.properties.entrySet()) {
            Value value = entry.getValue();
            switch (value.getKindCase()) {
                case BOOL_VALUE: options.put(entry.getKey(), value.getBoolValue()); break;
                case NUMBER_VALUE: options.put(entry.getKey(), value.getNumberValue()); break;
                default: break;
            }
        }
        return Collections.unmodifiableMap(options);
    }

    public static synchronized boolean modDisabled(String id) {
        String key = lower(id);
        if (disabledMods().contains(norm(id))) return true;
        if (Boolean.TRUE.equals(BEACON_DISABLED.get(key))) return true;
        Vesper settings = VESPER.get("mod_setting");
        if (settings != null) {
            Boolean direct = bool(settings.properties.get(key));
            Boolean enabled = bool(settings.properties.get(key + ".enabled"));
            if (Boolean.FALSE.equals(direct) || Boolean.FALSE.equals(enabled)) return true;
        }
        return false;
    }

    public static synchronized boolean macrosBlocked(String text) {
        String input = text == null ? "" : text.trim();
        if (autoTextSeen) {
            if (autoTextDisabled) return true;
            if (!whitelist.isEmpty()) {
                String first = firstWord(input);
                boolean allowed = false;
                for (String command : whitelist) if (first.equalsIgnoreCase(command)) { allowed = true; break; }
                if (!allowed) return true;
            }
        }
        Vesper auto = VESPER.get("auto_text_hotkey");
        if (auto == null) return false;
        if (!auto.enable || trueValue(auto, "block-text-inputs")) return true;
        if (!input.startsWith("/") && trueValue(auto, "block-chat-message-text-inputs")) return true;
        Value blocked = auto.properties.get("blocked-text-inputs");
        if (blocked != null && blocked.getKindCase() == Value.KindCase.LIST_VALUE) {
            String lower = input.toLowerCase(Locale.ROOT);
            for (Value prefix : blocked.getListValue().getValuesList())
                if (prefix.getKindCase() == Value.KindCase.STRING_VALUE
                        && lower.startsWith(prefix.getStringValue().toLowerCase(Locale.ROOT))) return true;
        }
        return false;
    }

    public static synchronized String macroBlockReason() {
        if (autoTextSeen && autoTextDisabled) return T.t("Macros are disabled");
        if (autoTextSeen && !whitelist.isEmpty()) return T.t("Only approved commands may be sent");
        Vesper auto = VESPER.get("auto_text_hotkey");
        if (auto != null && !auto.enable) return T.t("Macros are disabled");
        return T.t("This macro is restricted");
    }

    public static synchronized List<String> summary() {
        List<String> out = new ArrayList<String>();
        addMod(out, "freelook", "Freelook"); addMod(out, "minimap", "MiniMap");
        addMod(out, "schematica", "Schematica"); addMod(out, "togglesprint", "ToggleSprint");
        addMod(out, "togglesneak", "ToggleSneak"); addMod(out, "animations", "Animations");
        if (!modDisabled("togglesprint") && BEACON_LIMITED.contains("togglesprint")) out.add("ToggleSprint (limited)");
        if (!modDisabled("togglesneak") && BEACON_LIMITED.contains("togglesneak")) out.add("ToggleSneak (limited)");
        java.util.Set<String> listed = new java.util.HashSet<String>();
        for (String known : new String[] {"freelook", "minimap", "schematica", "togglesprint", "togglesneak", "animations"}) listed.add(known);
        for (String mod : disabledMods()) if (!listed.contains(mod)) out.add(mod);
        if (autoTextSeen && autoTextDisabled) out.add("Macros");
        else if (autoTextSeen && !whitelist.isEmpty()) out.add("Macros: only " + join(whitelist));
        else {
            Vesper auto = VESPER.get("auto_text_hotkey");
            if (auto != null && (!auto.enable || trueValue(auto, "block-text-inputs"))) out.add("Macros");
            else if (auto != null && (trueValue(auto, "block-chat-message-text-inputs") || auto.properties.containsKey("blocked-text-inputs"))) out.add("Some macros");
        }
        return Collections.unmodifiableList(out);
    }

    public static synchronized long version() { return revision; }

    public static synchronized Object serverRule(String key) {
        Vesper rules = VESPER.get("server_rule");
        return rules == null ? null : javaValue(rules.properties.get(key));
    }

    public static boolean competitiveGame() {
        return RelayRules.flag("competitive-game");
    }

    public static synchronized Object vesperValue(String module, String key) {
        Vesper settings = VESPER.get(lower(module));
        return settings == null || !settings.enable ? null : javaValue(settings.properties.get(key));
    }

    private static void addMod(List<String> out, String id, String label) { if (modDisabled(id)) out.add(label); }
    private static boolean trueValue(Vesper a, String key) { return Boolean.TRUE.equals(bool(a.properties.get(key))); }
    private static Boolean bool(Value value) { return value != null && value.getKindCase() == Value.KindCase.BOOL_VALUE ? value.getBoolValue() : null; }
    private static String lower(String value) { return value == null ? "" : value.toLowerCase(Locale.ROOT).replace("perspective", "freelook"); }
    private static String firstWord(String text) { int space = text.indexOf(' '); return space < 0 ? text : text.substring(0, space); }
    private static String join(List<String> values) { StringBuilder s = new StringBuilder(); for (String v : values) { if (s.length() > 0) s.append(' '); s.append(v); } return s.toString(); }
    private static Object javaValue(Value v) {
        if (v == null) return null;
        switch (v.getKindCase()) {
            case BOOL_VALUE: return v.getBoolValue(); case NUMBER_VALUE: return v.getNumberValue();
            case STRING_VALUE: return v.getStringValue(); case NULL_VALUE: return null;
            case LIST_VALUE: List<Object> list = new ArrayList<Object>(); for (Value x : v.getListValue().getValuesList()) list.add(javaValue(x)); return Collections.unmodifiableList(list);
            case STRUCT_VALUE: Map<String,Object> map = new LinkedHashMap<String,Object>(); for (Map.Entry<String,Value> e : v.getStructValue().getFieldsMap().entrySet()) map.put(e.getKey(), javaValue(e.getValue())); return Collections.unmodifiableMap(map);
            default: return null;
        }
    }

    private static final class Vesper {
        final boolean enable; final Map<String, Value> properties;
        Vesper(boolean enable, Map<String, Value> properties) { this.enable = enable; this.properties = properties; }
        @Override public boolean equals(Object o) { return o instanceof Vesper && enable == ((Vesper)o).enable && properties.equals(((Vesper)o).properties); }
        @Override public int hashCode() { return properties.hashCode() * 31 + (enable ? 1 : 0); }
    }
}
