package dev.envoy.render;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Locale;

import dev.envoy.module.nametag.AdventureText;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;

/**
 * Draws the Sapphire logo beside the name of a player on nametags sent by the server through Apollo.
 *
 * <p>It is drawn by {@code RankIcon} of the Sapphire mod, as on vanilla nametags, which is reached by reflection.
 */
public final class SapphireBadge {
    /**
     * The room for the logo to the left of the name, which equals {@code LabelsModule.BADGE_SPACE}.
     */
    public static final int SPACE = 12;
    private static Method color, draw;
    private static boolean missing;

    private SapphireBadge() {}

    private static boolean ready() {
        if (color == null && !missing) {
            try {
                Class<?> icon = Class.forName("dev.sui.social.RankIcon");
                color = icon.getMethod("colorFor", Entity.class);
                draw = icon.getMethod("draw", Entity.class, float.class, float.class, boolean.class, boolean.class);
            } catch (Throwable t) {
                missing = true;
            }
        }
        return color != null;
    }

    /**
     * Returns the index of the line with the logo, or -1.
     *
     * <p>This is the line with the name of the player, or line 0 closest to the head.
     */
    public static int line(Entity owner, List<List<AdventureText.Run>> lines) {
        if (!(owner instanceof EntityPlayer) || lines == null || lines.isEmpty() || !ready()) return -1;
        try {
            if ((Integer) color.invoke(null, owner) < 0) return -1;
        } catch (Throwable t) {
            missing = true;
            color = null;
            return -1;
        }
        String name = ((EntityPlayer) owner).getGameProfile().getName();
        if (name != null && !name.isEmpty()) {
            String wanted = name.toLowerCase(Locale.ROOT);
            for (int i = 0; i < lines.size(); i++) {
                StringBuilder plain = new StringBuilder();
                for (AdventureText.Run run : lines.get(i)) plain.append(run.display);
                if (strip(plain.toString()).toLowerCase(Locale.ROOT).contains(wanted)) return i;
            }
        }
        return 0;
    }

    /**
     * Draw the logo to the left of a line.
     *
     * @param textX Where the text of the line starts.
     * @param solid False for the faint copy.
     */
    public static void draw(Entity owner, float textX, float y, boolean solid) {
        if (!ready()) return;
        try {
            draw.invoke(null, owner, textX, y, solid, solid);
        } catch (Throwable t) {
            missing = true;
            color = null;
        }
    }

    private static String strip(String text) {
        return text.indexOf('§') < 0 ? text : text.replaceAll("§.", "");
    }
}
