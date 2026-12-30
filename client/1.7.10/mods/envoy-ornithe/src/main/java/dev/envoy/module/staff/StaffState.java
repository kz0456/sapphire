package dev.envoy.module.staff;

import dev.sapphire.text.T;
import dev.envoy.Envoy;
import dev.envoy.EnvoySettings;
import dev.envoy.module.nametag.AdventureText;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.ChatComponentText;

public final class StaffState {
    private static final String[] DETECT_TEXTS = {"mod mode", "staff", "vanish"};
    private static final Set<String> MODS = ConcurrentHashMap.newKeySet();
    private static volatile boolean vesper;
    private static volatile boolean tag;
    private static volatile boolean announced;

    private StaffState() {
    }

    public static boolean active() {
        return vesper || tag;
    }

    public static Set<String> mods() {
        return MODS;
    }

    public static boolean allowsNametags() {
        return vesper ? hasPermission("NAMETAGS") : tag;
    }

    public static boolean allowsXray() {
        return vesper && hasPermission("XRAY");
    }

    public static void vesperEnable(List<String> granted) {
        MODS.addAll(granted);
        vesper = true;
        publishChange();
    }

    public static void vesperDisable(List<String> revoked) {
        MODS.removeAll(revoked);
        vesper = !MODS.isEmpty();
        publishChange();
    }

    public static void ownTag(List<List<AdventureText.Run>> lines) {
        boolean detected = EnvoySettings.staffDetectTag && containsMarker(lines, selectedMarker());
        if (tag != detected) {
            tag = detected;
            publishChange();
        }
    }

    public static void clear() {
        boolean wasActive = active();
        MODS.clear();
        vesper = false;
        tag = false;
        announced = false;
        if (wasActive) {
            Envoy.LOGGER.info("[Staff] cleared, the server was left");
        }
    }

    private static boolean hasPermission(String expected) {
        for (String permission : MODS) {
            if (expected.equals(permission) || "STAFF_MODS".equals(permission) || permission.startsWith("MOD_")) return true;
        }
        return false;
    }

    private static String selectedMarker() {
        int index = Math.max(0, Math.min(DETECT_TEXTS.length - 1, EnvoySettings.staffDetectText));
        return DETECT_TEXTS[index];
    }

    private static boolean containsMarker(List<List<AdventureText.Run>> lines, String marker) {
        if (lines == null) {
            return false;
        }
        for (List<AdventureText.Run> line : lines) {
            StringBuilder plain = new StringBuilder();
            for (AdventureText.Run run : line) {
                plain.append(run.display);
            }
            String normalized = plain.toString().replaceAll("\u00a7.", "").toLowerCase(Locale.ROOT);
            if (normalized.contains(marker)) return true;
        }
        return false;
    }

    private static void publishChange() {
        boolean enabled = active();
        Envoy.LOGGER.info("[Staff] staff mode {} (apollo={}, tag={}, mods={})", new Object[]{enabled ? "on" : "off", vesper, tag, MODS});
        if (announced == enabled) {
            return;
        }
        announced = enabled;
        final String notice = enabled ? "Staff mode detected - the Staff card is now in the mods menu (server tags are shown while it lasts)." : "Staff mode ended - normal name tags are back.";
        Minecraft minecraft = Minecraft.getMinecraft();
        minecraft.addScheduledTask(() -> {
            if (minecraft.thePlayer != null) {
                minecraft.thePlayer.addChatMessage(new ChatComponentText(
                    EnumChatFormatting.BLUE + "[Sapphire] " + EnumChatFormatting.WHITE + T.t(notice)));
            }
        });
    }
}
