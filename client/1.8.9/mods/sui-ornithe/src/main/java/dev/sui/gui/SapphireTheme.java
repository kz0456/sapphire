package dev.sui.gui;

import dev.sui.render.Draw;
import net.minecraft.util.ResourceLocation;

public final class SapphireTheme {
    static final ResourceLocation LOGO = new ResourceLocation("sapphire", "ui/logo.png");
    static final int TEXT = 0xFFF2F4F8;
    static final int MUTED = 0xFFA8AEBB;
    static final int ACCENT = 0xFF4F8DFF;

    static final int DIM = 0xFF727987, ACCENT_SOFT = 0xFF8DB8FF;

    private SapphireTheme() { }

    static float reveal(float progress) {
        if (progress <= 0f) return 0f;
        if (progress >= 1f) return 1f;
        return 1f - (float) Math.pow(2, -10 * progress);
    }

    public static void plate(float x, float y, float w, float h, float hover, boolean primary) {
        float radius = Math.min(5f, h * .3f);
        int edge = Draw.lerpColor(primary ? 0x805C89D7 : 0x44FFFFFF, 0xCA8DB8FF, hover);
        int fill = Draw.lerpColor(primary ? 0xEF24344F : 0xEB14161B, primary ? 0xFF344D75 : 0xFF252B36, hover);
        Draw.rounded(x, y + 1, x + w, y + h + 1, radius, 0x5508090C);
        Draw.rounded(x, y, x + w, y + h, radius, edge);
        Draw.rounded(x + 1, y + 1, x + w - 1, y + h - 1, radius - 1, fill);
    }
}
