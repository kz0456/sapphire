package dev.envoy.module.waypoint;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import dev.envoy.EnvoySettings;
import dev.envoy.gui.GuiCreateWaypoint;
import net.minecraft.client.Minecraft;

/**
 * Adds an optional action to chat lines with block coordinates that creates a waypoint.
 */
public final class WaypointChat {
    private static final String COMMAND = "/sapphire_waypoint ";
    private static final String N = "(-?[0-9]{1,9})";
    private static final String TRIPLE = N + "\\s*,\\s*" + N + "\\s*,\\s*" + N;
    private static final Pattern BRACKETS = Pattern.compile("\\[\\s*" + TRIPLE + "\\s*\\]|\\(\\s*" + TRIPLE + "\\s*\\)");
    private static final Pattern LABELED = Pattern.compile("\\bX:\\s*" + N + "[,\\s]+Y:\\s*" + N + "[,\\s]+Z:\\s*" + N,
        Pattern.CASE_INSENSITIVE);
    private static final Pattern ACTION = Pattern.compile(N + " " + N + " " + N);

    private WaypointChat() { }

    public static String link(String text) {
        if (!EnvoySettings.waypoints || !EnvoySettings.waypointFromChat || text.length() > 4096) return null;
        Matcher labeled = LABELED.matcher(text);
        int[] coordinates;
        if (labeled.find()) coordinates = read(labeled, 1);
        else {
            Matcher brackets = BRACKETS.matcher(text);
            if (!brackets.find()) return null;
            coordinates = read(brackets, brackets.group(1) == null ? 4 : 1);
        }
        return coordinates == null ? null : COMMAND + coordinates[0] + " " + coordinates[1] + " " + coordinates[2];
    }

    /**
     * Handle the internal action.
     *
     * <p>It is used up even if the feature was switched off after the line arrived.
     */
    public static boolean handle(String message) {
        if (!message.startsWith(COMMAND)) return false;
        Minecraft mc = Minecraft.getMinecraft();
        if (!EnvoySettings.waypoints || !EnvoySettings.waypointFromChat || mc.thePlayer == null || mc.theWorld == null) return true;
        Matcher action = ACTION.matcher(message.substring(COMMAND.length()));
        int[] coordinates = action.matches() ? read(action, 1) : null;
        if (coordinates != null) mc.displayGuiScreen(new GuiCreateWaypoint(mc.currentScreen, coordinates[0], coordinates[1], coordinates[2]));
        return true;
    }

    private static int[] read(Matcher match, int start) {
        int x = Integer.parseInt(match.group(start)), y = Integer.parseInt(match.group(start + 1)), z = Integer.parseInt(match.group(start + 2));
        if (Math.abs(x) > 30_000_000 || Math.abs(y) > 2048 || Math.abs(z) > 30_000_000) return null;
        return new int[] {x, y, z};
    }
}
