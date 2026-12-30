package dev.sui.font;

import net.minecraft.util.ResourceLocation;

import java.util.HashMap;
import java.util.Map;

public final class Fonts {
    private static final ResourceLocation REGULAR_FILE = new ResourceLocation("sapphire", "ui/font/geist-r.ttf");
    private static final ResourceLocation BOLD_FILE = new ResourceLocation("sapphire", "ui/font/geist-b.ttf");
    private static final SapphireFontRenderer REGULAR = new SapphireFontRenderer(REGULAR_FILE, 9);
    private static final SapphireFontRenderer BOLD = new SapphireFontRenderer(BOLD_FILE, 10);
    private static final SapphireFontRenderer HUD = new SapphireFontRenderer(REGULAR_FILE, 9, 6);
    private static final Map<Float, SapphireFontRenderer> SIZED = new HashMap<>();
    private static final Map<Float, SapphireFontRenderer> SIZED_BOLD = new HashMap<>();

    public static SapphireFontRenderer regular() { return REGULAR; }
    public static SapphireFontRenderer bold() { return BOLD; }
    public static SapphireFontRenderer hud() { return HUD; }

    /**
     * Returns a HUD face rasterized independently of the menu's GUI scale. One instance is kept per size.
     */
    public static SapphireFontRenderer hudFace(float size, boolean bold) {
        return new SapphireFontRenderer(bold ? BOLD_FILE : REGULAR_FILE, size, 6);
    }

    /**
     * Returns the regular face at another size. This is cached, so each size builds its own glyph atlas once.
     */
    public static synchronized SapphireFontRenderer regular(float size) {
        SapphireFontRenderer font = SIZED.get(size);
        if (font == null) {
            font = new SapphireFontRenderer(REGULAR_FILE, size);
            SIZED.put(size, font);
        }
        return font;
    }

    /**
     * Returns the bold face at another size. This is cached, so each size builds its own glyph atlas once.
     */
    public static synchronized SapphireFontRenderer bold(float size) {
        SapphireFontRenderer font = SIZED_BOLD.get(size);
        if (font == null) {
            font = new SapphireFontRenderer(BOLD_FILE, size);
            SIZED_BOLD.put(size, font);
        }
        return font;
    }

    private Fonts() { }
}
