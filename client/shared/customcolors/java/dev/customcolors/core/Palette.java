package dev.customcolors.core;

/**
 * A color table of a pack, which is either a single color or the pixels of an image as RGB.
 *
 * <p>An image can be read as a map of temperature and rainfall, as a list of entries row by row, or as the entries of its
 * first row.
 */
public final class Palette {
    private final int[] rgb;
    private final int width;
    private final int height;
    private final boolean solid;

    private Palette(int[] rgb, int width, int height, boolean solid) {
        this.rgb = rgb;
        this.width = width;
        this.height = height;
        this.solid = solid;
    }

    public static Palette solid(int rgb) {
        return new Palette(new int[] {rgb & 0xFFFFFF}, 1, 1, true);
    }

    /**
     * Create a palette from a copy of the pixels. Returns null if the image is empty or inconsistent.
     */
    public static Palette image(int[] argb, int width, int height) {
        if (argb == null || width <= 0 || height <= 0 || argb.length < width * height) {
            return null;
        }
        int[] copy = new int[width * height];
        for (int i = 0; i < copy.length; i++) {
            copy[i] = argb[i] & 0xFFFFFF;
        }
        return new Palette(copy, width, height, false);
    }

    public boolean isSolid() {
        return solid;
    }

    public int width() {
        return width;
    }

    public int height() {
        return height;
    }

    /**
     * Returns the number of entries if the image is read as a list.
     */
    public int size() {
        return rgb.length;
    }

    /**
     * Returns an entry of the list, limited to its range.
     */
    public int entry(int i) {
        if (i < 0) {
            i = 0;
        } else if (i >= rgb.length) {
            i = rgb.length - 1;
        }
        return rgb[i];
    }

    /**
     * Returns the blended color for the climate of a biome.
     *
     * <p>Temperature increases to the left, and rainfall (scaled by temperature) to the top. The bottom right corner is 0
     * for both.
     */
    public int climate(float temperature, float rainfall) {
        if (solid) {
            return rgb[0];
        }
        float t = clamp01(temperature);
        float r = clamp01(rainfall) * t;
        float fx = (1.0F - t) * (width - 1);
        float fy = (1.0F - r) * (height - 1);
        int x0 = (int) fx;
        int y0 = (int) fy;
        int x1 = Math.min(x0 + 1, width - 1);
        int y1 = Math.min(y0 + 1, height - 1);
        float ax = fx - x0;
        float ay = fy - y0;
        int top = mix(rgb[y0 * width + x0], rgb[y0 * width + x1], ax);
        int bottom = mix(rgb[y1 * width + x0], rgb[y1 * width + x1], ax);
        return mix(top, bottom, ay);
    }

    /**
     * Returns the blended color at a point along the list, from 0 for the first entry to 1 for the last.
     */
    public int along(float position) {
        if (rgb.length == 1) {
            return rgb[0];
        }
        float f = clamp01(position) * (rgb.length - 1);
        int i0 = (int) f;
        int i1 = Math.min(i0 + 1, rgb.length - 1);
        return mix(rgb[i0], rgb[i1], f - i0);
    }

    /**
     * Returns the first {@code count} pixels of the first row, or null if the image is narrower.
     *
     * <p>A palette with a single color fills every entry with it.
     */
    public int[] firstRow(int count) {
        int[] out = new int[count];
        if (solid) {
            java.util.Arrays.fill(out, rgb[0]);
            return out;
        }
        if (width < count) {
            return null;
        }
        System.arraycopy(rgb, 0, out, 0, count);
        return out;
    }

    public static int mix(int a, int b, float t) {
        if (t <= 0.0F) {
            return a;
        }
        if (t >= 1.0F) {
            return b;
        }
        int ar = (a >> 16) & 255;
        int ag = (a >> 8) & 255;
        int ab = a & 255;
        int r = ar + Math.round((((b >> 16) & 255) - ar) * t);
        int g = ag + Math.round((((b >> 8) & 255) - ag) * t);
        int bl = ab + Math.round(((b & 255) - ab) * t);
        return (r << 16) | (g << 8) | bl;
    }

    static float clamp01(float v) {
        return v < 0.0F ? 0.0F : (v > 1.0F ? 1.0F : v);
    }
}
