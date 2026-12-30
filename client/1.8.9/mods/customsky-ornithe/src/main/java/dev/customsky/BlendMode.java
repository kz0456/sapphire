package dev.customsky;

import net.minecraft.client.renderer.GlStateManager;


enum BlendMode {
    ALPHA(0x0302, 0x0303, false, true),
    ADD(0x0302, 1, false, true),
    SUBTRACT(0x0307, 0, true, false),
    MULTIPLY(0x0306, 0x0303, true, true),
    DODGE(1, 1, true, false),
    BURN(0, 0x0301, true, false),
    SCREEN(1, 0x0301, true, false),
    OVERLAY(0x0306, 0x0300, true, false),
    REPLACE(-1, -1, false, true);

    private final int source, destination;
    private final boolean rgbFromBrightness, alphaFromBrightness;

    BlendMode(int source, int destination, boolean rgbFromBrightness, boolean alphaFromBrightness) {
        this.source = source;
        this.destination = destination;
        this.rgbFromBrightness = rgbFromBrightness;
        this.alphaFromBrightness = alphaFromBrightness;
    }

    /**
     * Returns the value {@link #apply} uses for red, green and blue.
     */
    float rgb(float brightness) {
        return rgbFromBrightness ? brightness : 1.0F;
    }

    /**
     * Returns the alpha {@link #apply} uses.
     */
    float alpha(float brightness) {
        return alphaFromBrightness ? brightness : 1.0F;
    }

    /**
     * Whether this layer is blended by its alpha, in which case fading must only lower the alpha.
     */
    boolean alphaBlended() {
        return source < 0 || destination == 771;
    }

    /**
     * Whether this is "replace", which does not blend.
     */
    boolean replaces() {
        return source < 0;
    }

    void apply(float brightness) {
        if (source < 0) {
            GlStateManager.disableBlend();
        } else {
            GlStateManager.enableBlend();
            GlStateManager.blendFunc(source, destination);
        }
        float rgb = rgbFromBrightness ? brightness : 1.0F;
        GlStateManager.color(rgb, rgb, rgb, alphaFromBrightness ? brightness : 1.0F);
    }

    static BlendMode parse(String text) {
        if (text == null) return ADD;
        try {
            return valueOf(text.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return ADD;
        }
    }
}
