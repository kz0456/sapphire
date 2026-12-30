package dev.fastpacks.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;

/**
 * The render state calls of the shared pack screen code, through Minecraft's state cache.
 */
public final class Gl {
    private Gl() {}

    public static int scale(Minecraft mc) { return new ScaledResolution(mc).getScaleFactor(); }

    public static void color(int argb) {
        GlStateManager.color((argb >> 16 & 255) / 255f, (argb >> 8 & 255) / 255f, (argb & 255) / 255f, (argb >>> 24) / 255f);
    }

    public static void white() { GlStateManager.color(1, 1, 1, 1); }

    /**
     * Begins plain alpha blending with no alpha test, which keeps faint anti-aliased edges.
     */
    public static void beginBlend(boolean texture) {
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        GlStateManager.disableAlpha();
        if (texture) GlStateManager.enableTexture2D(); else GlStateManager.disableTexture2D();
    }

    public static void endBlend() {
        GlStateManager.enableTexture2D();
        GlStateManager.enableAlpha();
        GlStateManager.disableBlend();
        white();
    }
}
