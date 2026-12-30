package dev.customcolors.core;

import java.util.Properties;

/**
 * Measures the advances of glyphs on a font sheet in vanilla units, where the sheet is 128 units wide and a cell is 8.
 *
 * <p>The advance of a glyph is the distance from the left edge of the cell to the right edge of its last visible column,
 * plus one unit of spacing. Packs are drawn for these. A sheet of the game's own size measures exactly as in the game,
 * and a larger one keeps its half and quarter units.
 */
public final class GlyphMeasure {
    /**
     * The advance of a cell without a visible pixel, which is the unit of spacing.
     */
    public static final float BLANK = 1.0F;

    /**
     * The highest alpha that does not count as visible.
     */
    private static final int FAINT = 16;

    private GlyphMeasure() {
    }

    /**
     * Returns the advance of the space for a sheet that is {@code imageWidth} pixels wide.
     *
     * <p>With cells of up to 8 pixels, it is as wide as a glyph that ends in the third column, which gives the 4 units of
     * the game. With larger cells, it is as wide as one that ends in column 1.5 times the scale of the sheet, which
     * gives 3 units at 256 pixels and 2.75 at 512. Packs with larger sheets are spaced for this narrower space.
     */
    public static float space(int imageWidth) {
        float scale = imageWidth / 128.0F;
        int lastColumn = imageWidth / 16 <= 8 ? (int) (2.0F * scale) : (int) (1.5F * scale);
        return (lastColumn + 1) / scale + 1.0F;
    }

    /**
     * Returns the 256 advances, where entry 32 is the space.
     *
     * @param overrides Values that replace single entries, or null. Its keys are {@code width.N} with N from 0 to 255,
     *     and a value can be up to two cells.
     */
    public static float[] advances(int[] argb, int imageWidth, int imageHeight, Properties overrides) {
        float[] out = new float[256];
        int cellW = Math.max(1, imageWidth / 16);
        int cellH = Math.max(1, imageHeight / 16);
        float unit = 128.0F / Math.max(1, imageWidth);
        for (int cell = 0; cell < 256; cell++) {
            int left = (cell % 16) * cellW;
            int top = (cell / 16) * cellH;
            int last = -1;
            for (int col = cellW - 1; col >= 0 && last < 0; col--) {
                int x = left + col;
                if (x >= imageWidth) {
                    continue;
                }
                for (int row = 0; row < cellH; row++) {
                    int y = top + row;
                    if (y >= imageHeight) {
                        break;
                    }
                    if (((argb[y * imageWidth + x] >>> 24) & 255) > FAINT) {
                        last = col;
                        break;
                    }
                }
            }
            out[cell] = last < 0 ? BLANK : (last + 1) * unit + 1.0F;
        }
        float space = space(imageWidth);
        if (overrides != null) {
            for (String key : overrides.stringPropertyNames()) {
                if (!key.startsWith("width.")) {
                    continue;
                }
                try {
                    int code = Integer.parseInt(key.substring(6).trim());
                    float value = Float.parseFloat(overrides.getProperty(key).trim());
                    // some packs advance beyond one cell on purpose, so only reject infinite and excessive values
                    if (code >= 0 && code < 256 && value >= 0.0F && value <= 16.0F) {
                        if (code == 32) {
                            space = value;
                        } else {
                            out[code] = value;
                        }
                    }
                } catch (RuntimeException ignored) {
                    // a bad line is skipped
                }
            }
        }
        out[32] = space;
        return out;
    }

    /**
     * Whether there is a {@code width.N} line, which means that the pack sets advances of its own.
     */
    public static boolean hasWidths(Properties overrides) {
        if (overrides == null) {
            return false;
        }
        for (String key : overrides.stringPropertyNames()) {
            if (key.startsWith("width.")) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether a sheet at the game's own location is drawn with the measured advances.
     *
     * <p>This is the case if it is larger than the game's 128 pixels, as the game would use whole advances and a space of
     * 4 units, or if the pack sets advances for it. The game keeps its own sheet and those of the same size.
     */
    public static boolean measuredInPlace(int imageWidth, Properties overrides) {
        return imageWidth > 128 || hasWidths(overrides);
    }
}
