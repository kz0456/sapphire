package dev.envoy.module.waypoint;

import dev.sapphire.replay.ReplayState;
import dev.sapphire.text.T;
import dev.envoy.EnvoyConfig;
import dev.envoy.EnvoySettings;
import dev.envoy.platform.WaypointPlatform;
import dev.envoy.gui.EnvoyGuiController;
import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;

/**
 * Handles the key bindings of waypoints and detects the player's death.
 */
public final class WaypointController {
    private static final KeyBinding CREATE = new KeyBinding(
        "Create a Waypoint", EnvoySettings.waypointKeyCode, "Waypoints");
    private static final KeyBinding MANAGE = new KeyBinding(
        "Manage Waypoints", EnvoySettings.waypointManageKeyCode, "Waypoints");
    private static final KeyBinding QUICK = new KeyBinding(
        "Quick add waypoint", EnvoySettings.waypointQuickKeyCode, "Waypoints");
    private static final KeyBinding TOGGLE = new KeyBinding(
        "Toggle waypoint visibility", EnvoySettings.waypointToggleKeyCode, "Waypoints");
    private static final KeyBinding[] BINDINGS = {CREATE, MANAGE, QUICK, TOGGLE};
    private static boolean installed;
    private static boolean previouslyDead;
    private static boolean visible = true;

    private WaypointController() { }

    public static void tick() {
        Minecraft minecraft = Minecraft.getMinecraft();
        VesperMarkers.tick(System.nanoTime());
        if (minecraft.theWorld != null && minecraft.thePlayer != null && minecraft.thePlayer.isEntityAlive()) {
            double x = minecraft.thePlayer.posX;
            double y = WaypointPlatform.feetY(minecraft);
            double z = minecraft.thePlayer.posZ;
            WaypointState.reachedRally(x, y, z);
            VesperMarkers.reachedRally(x, y, z);
        }
        installBindings(minecraft);
        persistBindingChanges();
        dispatchKeyPresses(minecraft);
        observeDeath(minecraft);
    }

    private static void dispatchKeyPresses(Minecraft minecraft) {
        boolean active = EnvoySettings.waypoints && canOpenScreen(minecraft);
        while (MANAGE.isPressed()) {
            if (active) EnvoyGuiController.requestOpenWaypointManager();
        }
        while (CREATE.isPressed()) {
            if (active) EnvoyGuiController.requestCreateWaypoint();
        }
        while (QUICK.isPressed()) {
            if (active) addQuickWaypoint(minecraft);
        }
        while (TOGGLE.isPressed()) {
            if (active) visible = !visible;
        }
    }

    public static boolean visible() {
        return visible || ReplayState.active;
    }

    private static boolean canOpenScreen(Minecraft minecraft) {
        return minecraft.theWorld != null && minecraft.thePlayer != null && minecraft.currentScreen == null;
    }

    private static void observeDeath(Minecraft minecraft) {
        if (minecraft.theWorld == null || minecraft.thePlayer == null) {
            previouslyDead = false;
            return;
        }
        boolean deadNow = minecraft.thePlayer.getHealth() <= 0.0F || minecraft.thePlayer.isDead;
        if (deadNow && !previouslyDead && EnvoySettings.waypoints && EnvoySettings.deathWaypoints) recordDeath(minecraft);
        previouslyDead = deadNow;
    }

    private static void recordDeath(Minecraft minecraft) {
        String time = new SimpleDateFormat("HH:mm").format(new Date());
        addWaypoint(minecraft, "Death (" + time + ")", 0xFFFF3333, LocalWaypoints.Kind.DEATH);
        if (EnvoySettings.limitDeathWaypoints) LocalWaypoints.trimDeaths(EnvoySettings.deathWaypointCount);
    }

    private static void addWaypoint(Minecraft minecraft, String name, int color, LocalWaypoints.Kind kind) {
        LocalWaypoints.add(name,
            floor(minecraft.thePlayer.posX), floor(minecraft.thePlayer.posY),
            floor(minecraft.thePlayer.posZ), color, kind);
    }

    private static void addQuickWaypoint(Minecraft minecraft) {
        int x = floor(minecraft.thePlayer.posX);
        int y = floor(minecraft.thePlayer.posY);
        int z = floor(minecraft.thePlayer.posZ);
        String name = formatQuickName(T.t(EnvoySettings.quickWaypointNameFormat), x, y, z, LocalWaypoints.currentDimension());
        LocalWaypoints.add(name, x, y, z, EnvoySettings.defaultWaypointColor, LocalWaypoints.Kind.QUICK);
    }

    static String formatQuickName(String format, int x, int y, int z, int dimension) {
        if (format == null || format.trim().isEmpty()) return EnvoySettings.DEFAULT_QUICK_WAYPOINT_NAME;
        String world;
        switch (dimension) {
            case 0: world = "Overworld"; break;
            case -1: world = "The_nether"; break;
            case 1: world = "The_end"; break;
            default: world = "Dimension " + dimension; break;
        }
        return format.replace("$X", Integer.toString(x)).replace("$Y", Integer.toString(y))
            .replace("$Z", Integer.toString(z)).replace("$W", world);
    }

    private static int floor(double coordinate) {
        return (int) Math.floor(coordinate);
    }

    private static void persistBindingChanges() {
        int createCode = CREATE.getKeyCode();
        int manageCode = MANAGE.getKeyCode();
        int quickCode = QUICK.getKeyCode();
        int toggleCode = TOGGLE.getKeyCode();
        if (createCode == EnvoySettings.waypointKeyCode && manageCode == EnvoySettings.waypointManageKeyCode
            && quickCode == EnvoySettings.waypointQuickKeyCode && toggleCode == EnvoySettings.waypointToggleKeyCode) return;
        EnvoySettings.waypointKeyCode = createCode;
        EnvoySettings.waypointManageKeyCode = manageCode;
        EnvoySettings.waypointQuickKeyCode = quickCode;
        EnvoySettings.waypointToggleKeyCode = toggleCode;
        try { EnvoyConfig.save(); } catch (Throwable ignored) { }
    }

    private static void installBindings(Minecraft minecraft) {
        if (installed || minecraft.gameSettings == null) return;
        for (KeyBinding binding : BINDINGS) restoreOption(minecraft, binding);
        KeyBinding[] existing = minecraft.gameSettings.keyBindings;
        KeyBinding[] expanded = Arrays.copyOf(existing, existing.length + BINDINGS.length);
        System.arraycopy(BINDINGS, 0, expanded, existing.length, BINDINGS.length);
        minecraft.gameSettings.keyBindings = expanded;
        KeyBinding.resetKeyBindingArrayAndHash();
        installed = true;
    }

    private static void restoreOption(Minecraft minecraft, KeyBinding binding) {
        File options = new File(minecraft.mcDataDir, "options.txt");
        if (!options.isFile()) return;
        String prefix = "key_" + binding.getKeyDescription() + ":";
        try {
            for (String line : Files.readAllLines(options.toPath(), StandardCharsets.UTF_8)) {
                if (line.startsWith(prefix)) {
                    binding.setKeyCode(Integer.parseInt(line.substring(prefix.length()).trim()));
                    return;
                }
            }
        } catch (Exception ignored) { }
    }
}
