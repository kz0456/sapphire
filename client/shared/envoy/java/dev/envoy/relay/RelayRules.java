package dev.envoy.relay;

import dev.envoy.rules.ServerRules;

/**
 * The rules that apply to the current connection to Elevate.
 */
public final class RelayRules {
    private static volatile boolean active;

    private RelayRules() { }

    public static void begin() { active = true; }
    public static void end() { active = false; }
    public static boolean active() { return active; }

    public static boolean flag(String key) {
        return active && Boolean.TRUE.equals(ServerRules.serverRule(key));
    }

    public static boolean chunkReloadBlocked() { return flag("disable-chunk-reloading"); }
    public static boolean broadcastingBlocked() { return flag("disable-broadcasting"); }
    public static boolean antiPortalTraps() { return flag("anti-portal-traps"); }

    public static boolean combatFlag(String key) {
        return active && Boolean.TRUE.equals(ServerRules.vesperValue("combat", key));
    }

    public static boolean competitiveCommand(String message) {
        if (!flag("competitive-game") || message == null) return false;
        String trimmed = message.trim();
        int space = trimmed.indexOf(' ');
        String command = space < 0 ? trimmed : trimmed.substring(0, space);
        Object configured = ServerRules.serverRule("competitive-commands");
        Iterable<?> commands = configured instanceof Iterable ? (Iterable<?>) configured
            : java.util.Arrays.asList("/server", "/servers", "/hub");
        for (Object candidate : commands) {
            if (candidate instanceof String && command.equalsIgnoreCase(((String) candidate).trim())) return true;
        }
        return false;
    }

    public static float gamma(float local) {
        return flag("override-brightness")
            ? (float) number("brightness", 50, 1, 10000) / 100.0F : local;
    }

    public static float nametagDistance(float local) {
        return flag("override-nametag-render-distance")
            ? (float) number("nametag-render-distance", 64, 1, 96) : local;
    }

    public static int chatLength(int local) {
        return flag("override-max-chat-length")
            ? (int) number("max-chat-length", 256, 1, 256) : local;
    }

    private static double number(String key, double fallback, double min, double max) {
        Object value = ServerRules.serverRule(key);
        if (!(value instanceof Number)) return fallback;
        double number = ((Number) value).doubleValue();
        if (Double.isNaN(number) || Double.isInfinite(number)) return fallback;
        return Math.max(min, Math.min(max, number));
    }
}
