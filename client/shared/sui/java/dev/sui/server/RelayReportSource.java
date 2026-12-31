package dev.sui.server;

import dev.sui.Sui;
import dev.sui.extra.InputExtra;
import dev.sui.feature.oldanimations.OldAnimationsModule;
import dev.sui.hud.AbstractHudModule;
import dev.sui.hud.HudManager;
import dev.sui.hud.Setting;
import dev.sui.hud.module.ToggleSprintModule;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Provides the current settings of the HUD to the Elevate add-on.
 */
public final class RelayReportSource {
    private static final Map<String, String> MODULE_KEYS = moduleKeys();
    private static final Map<String, Map<String, String>> OPTIONS = optionKeys();

    private RelayReportSource() { }

    /**
     * Returns the settings, or null if the HUD is not ready yet.
     *
     * <p>Called by Envoy on the game thread.
     */
    public static Map<String, Object> snapshot() {
        HudManager hud = Sui.hud();
        if (hud == null) return null;
        ServerRulesBridge.refresh();
        return snapshot(hud.modules());
    }

    static Map<String, Object> snapshot(Iterable<AbstractHudModule> modules) {
        Map<String, Object> result = new LinkedHashMap<>();
        for (AbstractHudModule module : modules) {
            String key = module instanceof InputExtra ? ((InputExtra) module).reportKey() : moduleKey(module.name());
            if (key == null) continue;
            if ("lighting".equals(key) && !net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("fullbright")) continue;
            // the module on 1.7.10 keeps saved preferences for animations that are already part of vanilla
            if (module instanceof OldAnimationsModule && !((OldAnimationsModule) module).visible()) continue;
            boolean enabled = module.enabled();
            result.put(key + ".enabled", enabled);
            Map<String, String> options = OPTIONS.get(key);
            for (Setting<?> setting : module.settings()) {
                String reportKey = options == null ? null : options.get(setting.name());
                if (reportKey != null) {
                    Object value = setting.get();
                    if (value instanceof Boolean) {
                        result.put(reportKey, "toggle-sneak".equals(key) && !enabled ? false : value);
                    } else if (value instanceof Number) {
                        result.put(reportKey, value);
                    }
                } else if ("toggle-sneak".equals(key) && "Sprint".equals(setting.name())) {
                    Object sprint = ((ToggleSprintModule) module).mode();
                    result.put("toggle-sneak.toggle-sprint", enabled && ToggleSprintModule.TOGGLE.equals(sprint));
                    result.put("toggle-sneak.always-sprint", enabled && ToggleSprintModule.ALWAYS.equals(sprint));
                }
            }
            if ("lighting".equals(key)) result.put("lighting.full-bright", ((dev.sui.feature.fullbright.FullbrightModule) module).bright());
        }
        return result;
    }

    static String moduleKey(String name) {
        return MODULE_KEYS.get(name);
    }

    /**
     * Connect a setting to its Apollo key when a module is created.
     */
    public static void bindOption(String name, Setting<?> setting) {
        String module = moduleKey(name);
        if ("toggle-sneak".equals(module) && "Sprint".equals(setting.name()) && setting instanceof Setting.Choice) {
            Setting.Choice choice = (Setting.Choice) setting;
            choice.bindServerOverride(() -> sprintOverride(choice.userValue()));
            return;
        }
        if ("toggle-sneak".equals(module) && "Always sprint".equals(setting.name()) && setting instanceof Setting.Toggle) {
            ((Setting.Toggle) setting).bindServerOverride(RelayReportSource::alwaysSprintOverride);
            return;
        }
        Map<String, String> options = OPTIONS.get(module);
        String key = options == null ? null : options.get(setting.name());
        if (key == null) return;
        if (setting instanceof Setting.Toggle) {
            ((Setting.Toggle) setting).bindServerOverride(() -> ServerRulesBridge.booleanOption(key));
        } else if (setting instanceof Setting.Slider) {
            Setting.Slider slider = (Setting.Slider) setting;
            float max = "block-outline.block-outline-width".equals(key) ? 10f : slider.max();
            float min = "waypoints.max-death-waypoints".equals(key) ? 1f : slider.min();
            slider.bindServerOverride(() -> ServerRulesBridge.numericOption(key, min, max));
        }
    }

    /**
     * Returns whether the server's rule forces "Always sprint" on or off.
     *
     * <p>It is off if the server requires toggle sprint.
     */
    private static Boolean alwaysSprintOverride() {
        Boolean always = ServerRulesBridge.booleanOption("toggle-sneak.always-sprint");
        if (always != null) return always;
        return Boolean.TRUE.equals(ServerRulesBridge.booleanOption("toggle-sneak.toggle-sprint")) ? Boolean.FALSE : null;
    }

    private static String sprintOverride(String local) {
        Boolean always = ServerRulesBridge.booleanOption("toggle-sneak.always-sprint");
        Boolean toggle = ServerRulesBridge.booleanOption("toggle-sneak.toggle-sprint");
        if (Boolean.TRUE.equals(always)) return ToggleSprintModule.ALWAYS;
        if (Boolean.TRUE.equals(toggle)) return ToggleSprintModule.TOGGLE;
        if ((Boolean.FALSE.equals(always) && ToggleSprintModule.ALWAYS.equals(local))
                || (Boolean.FALSE.equals(toggle) && ToggleSprintModule.TOGGLE.equals(local))) return ToggleSprintModule.OFF;
        return null;
    }

    private static Map<String, Map<String, String>> optionKeys() {
        Map<String, Map<String, String>> options = new LinkedHashMap<>();
        options.put("nametag", options("nametag",
                "Shadow under letters", "nametag-shadow",
                "Show my own name", "nametag"));
        options.put("nick-hider", options("nick-hider",
                "Hide my name", "hide-real-name",
                "Hide my skin", "hide-own-skin",
                "Hide other skins", "hide-others-skin"));
        options.put("freelook", options("freelook",
                "Reverse sideways", "invert-yaw",
                "Reverse up and down", "invert-pitch"));
        options.put("chat", options("chat",
                "Chat text shadow", "chat-shadow",
                "Smooth chat", "smooth-chat",
                "Stack repeated messages", "stack-messages",
                "Timestamps", "chat-timestamps"));
        options.put("block-outline", options("block-outline",
                "Outline", "block-outline",
                "Outline width", "block-outline-width",
                "Fill", "block-overlay"));
        options.put("toggle-sneak", options("toggle-sneak",
                "Fly boost amount", "fly-boost-amount",
                "Toggle sneak", "toggle-sneak",
                "Sneak in containers", "toggle-sneak-container",
                "Fly boost", "fly-boost"));
        options.put("waypoints", options("waypoints",
                "Show distance", "waypoint-show-distance",
                "Show beams", "waypoint-beams",
                "Text shadow", "text-shadow",
                "Create a waypoint on death", "death-waypoint",
                "Death waypoints to keep", "max-death-waypoints"));
        options.put("one-seven-visuals", options("one-seven-visuals",
                "Always Swing", "always-swing"));
        return options;
    }

    private static Map<String, String> options(String module, String... pairs) {
        Map<String, String> keys = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) keys.put(pairs[i], module + "." + pairs[i + 1]);
        return keys;
    }

    private static Map<String, String> moduleKeys() {
        Map<String, String> keys = new LinkedHashMap<>();
        keys.put("Armour status", "armorstatus");
        keys.put("BetterHurtCam", "hurt-cam");
        keys.put("Block Overlay", "block-outline");
        keys.put("Boss bar", "bossbar");
        keys.put("Chat", "chat");
        keys.put("Chat Macros", "auto-text-hotkey");
        keys.put("Combo", "combo");
        keys.put("Coordinates", "coordinates");
        keys.put("CPS", "cps");
        keys.put("Crosshair", "crosshair");
        keys.put("Direction", "direction-hud");
        keys.put("FPS", "fps");
        keys.put("FOVChanger", "fov");
        keys.put("Freelook", "freelook");
        keys.put("Fullbright", "lighting");
        keys.put("Hitboxes", "hitbox");
        keys.put("Keystrokes", "keystrokes");
        keys.put("Menu Blur", "menu-blur");
        keys.put("Nametags", "nametag");
        keys.put("Nick Hider", "nick-hider");
        keys.put("Old Animations", "one-seven-visuals");
        keys.put("Ping", "ping");
        keys.put("Potion counter", "potion-counter");
        keys.put("Potion status", "potion-effects");
        keys.put("Reach", "reach-display");
        keys.put("Resource packs", "pack-display");
        keys.put("Saturation", "saturation");
        keys.put("Scoreboard", "scoreboard");
        keys.put("Tab List", "tab");
        keys.put("Time Changer", "time-changer");
        keys.put("Toggle sprint", "toggle-sneak");
        keys.put("Waypoints", "waypoints");
        keys.put("Zoom", "zoom");
        return keys;
    }
}
