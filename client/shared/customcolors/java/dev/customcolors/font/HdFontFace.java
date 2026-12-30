package dev.customcolors.font;

import net.minecraft.util.ResourceLocation;

/**
 * The high-resolution replacement of a font sheet in a pack, with its measured advances.
 */
public final class HdFontFace {
    public final ResourceLocation sheet;

    /**
     * The advance of each of the 256 cells in vanilla units, where entry 32 is the space.
     */
    private final float[] advances;
    public final float space;
    public final int roundedSpace;

    /**
     * Whether the sheet is in the game's own place.
     *
     * <p>The game then draws the glyphs itself with the whole advances of {@link #fillWidths}, as other mods batch this.
     * Only the space and the advances set by the pack come from here.
     */
    public final boolean inPlace;

    public HdFontFace(ResourceLocation sheet, float[] advances) {
        this(sheet, advances, false);
    }

    public HdFontFace(ResourceLocation sheet, float[] advances, boolean inPlace) {
        this.sheet = sheet;
        this.advances = advances;
        this.space = advances[32];
        this.roundedSpace = Math.round(space);
        this.inPlace = inPlace;
    }

    public float advance(int cell) {
        return advances[cell & 255];
    }

    /**
     * Put the rounded advances into vanilla's integer width table.
     *
     * <p>The game draws a glyph one unit narrower than its entry. A sheet drawn by the game is limited to 9, as a wider
     * advance would show the next cell.
     */
    public void fillWidths(int[] charWidth) {
        int n = Math.min(charWidth.length, 256);
        for (int i = 0; i < n; i++) {
            int whole = Math.round(advances[i]);
            charWidth[i] = inPlace ? Math.min(whole, 9) : whole;
        }
    }
}
