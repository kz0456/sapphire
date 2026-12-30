package dev.bakeplus;

import java.util.HashMap;
import java.util.Map;
import org.lwjgl.opengl.GL11;

/**
 * Keeps the 3D item mesh of {@code ItemRenderer.renderItemIn2D} as display lists.
 *
 * <p>This is used by held items, dropped items in fancy graphics and the enchantment glint over both. The game rebuilds
 * that mesh every frame, which is 66 quads for a 16x item and 1,026 for a glint, drawn twice. The vertices only depend
 * on the arguments, so a list compiled from the game's own method has the same geometry.
 */
public final class ItemMeshCache {
    /**
     * Whether the cache is used. Can be turned off with {@code -Dsapphire.itemmeshcache=false}.
     */
    public static boolean enabled = !"false".equalsIgnoreCase(System.getProperty("sapphire.itemmeshcache"));

    /**
     * The most meshes that are kept before the cache starts again, as a resource reload leaves old atlas positions
     * behind.
     */
    private static final int LIMIT = 512;

    private static final Map<Key, Integer> LISTS = new HashMap<>();
    private static final Key PROBE = new Key();

    /**
     * The list that is being compiled from the game's own method, or 0.
     */
    private static int compiling;

    private ItemMeshCache() {
    }

    /**
     * Whether the glint leaves out the strips that cannot be seen. Can be turned off with
     * {@code -Dsapphire.glintstrips=false}.
     *
     * <p>The glint draws a mesh of 256 x 256 over the item under an EQUAL depth test, so it is only visible where it is
     * exactly on the surface of the item. Strips between the texels of the item are inside of it and never pass the
     * test, but still cost GPU time. The glint therefore only keeps its faces and the strips on the texel grid of the
     * item. Their corners are the same binary fractions, so the depths match exactly.
     */
    public static boolean glintStrips = !"false".equalsIgnoreCase(System.getProperty("sapphire.glintstrips"));

    /**
     * The texel grid and thickness of the last item that was drawn, not counting a glint.
     */
    private static int lastWidth, lastHeight;
    private static float lastThickness = Float.NaN;

    /**
     * The grid (width << 16 | height) for the quads of the list that is being compiled, or 0.
     */
    private static int compilingGrid;

    /**
     * Returns the grid a glint mesh can be reduced to (width << 16 | height), or 0.
     *
     * <p>Called for every renderItemIn2D call. An item only stores its grid. A glint is a 256 x 256 mesh from 0,0 to 1,1
     * with the same thickness as the item right before it, under an EQUAL depth test, and the grid of that item has to
     * divide 256.
     */
    public static int glintGrid(float maxU, float minV, float minU, float maxV, int width, int height, float thickness) {
        boolean glintShape = width == 256 && height == 256 && maxU == 0.0F && minV == 0.0F && minU == 1.0F && maxV == 1.0F;
        if (!glintShape) {
            lastWidth = width;
            lastHeight = height;
            lastThickness = thickness;
            return 0;
        }
        if (!glintStrips || !enabled || Float.floatToIntBits(thickness) != Float.floatToIntBits(lastThickness)) {
            return 0;
        }
        int w = lastWidth, h = lastHeight;
        if (w <= 0 || h <= 0 || w >= 256 || h >= 256 || 256 % w != 0 || 256 % h != 0) {
            return 0;
        }
        if (GL11.glGetInteger(GL11.GL_DEPTH_FUNC) != GL11.GL_EQUAL) {
            return 0;
        }
        return w << 16 | h;
    }

    /**
     * Returns the grid for the quads being drawn, or 0. This is only set while the list of a glint is compiled.
     */
    public static int compilingGrid() {
        return compilingGrid;
    }

    /**
     * Remove the strips that are not on the grid from a buffer of GL_QUADS.
     *
     * <p>A strip is a quad where all corners have the same x or y, and it is kept if that coordinate times the grid size
     * is a whole number.
     * @return The number of ints that are left, with 8 per vertex as in 1.7.10's tessellator.
     */
    public static int keepGridQuads(int[] raw, int ints, int grid) {
        int gridW = grid >>> 16, gridH = grid & 0xFFFF;
        int out = 0;
        for (int quad = 0; quad + 32 <= ints; quad += 32) {
            boolean keep;
            int x0 = raw[quad], y0 = raw[quad + 1];
            if (x0 == raw[quad + 8] && x0 == raw[quad + 16] && x0 == raw[quad + 24]) {
                keep = onGrid(Float.intBitsToFloat(x0), gridW);
            } else if (y0 == raw[quad + 9] && y0 == raw[quad + 17] && y0 == raw[quad + 25]) {
                keep = onGrid(Float.intBitsToFloat(y0), gridH);
            } else {
                keep = true;
            }
            if (keep) {
                if (out != quad) {
                    System.arraycopy(raw, quad, raw, out, 32);
                }
                out += 32;
            }
        }
        return out;
    }

    private static boolean onGrid(float value, int size) {
        float scaled = value * size;
        return scaled == (float) Math.floor(scaled);
    }

    /**
     * Returns the list for these arguments, or 0 if the game should draw the mesh itself.
     */
    public static int find(float maxU, float minV, float minU, float maxV, int width, int height, float thickness) {
        return find(maxU, minV, minU, maxV, width, height, thickness, 0);
    }

    /**
     * Works like {@link #find}, for a glint reduced to {@code grid}.
     *
     * <p>A grid of 0 is the full mesh.
     */
    public static int find(float maxU, float minV, float minU, float maxV, int width, int height, float thickness, int grid) {
        if (!enabled || compiling != 0) {
            return 0;
        }
        PROBE.set(maxU, minV, minU, maxV, width, height, thickness, grid);
        Integer list = LISTS.get(PROBE);
        return list == null ? 0 : list;
    }

    /**
     * Returns the list opened by {@link #begin}, or 0 if none is being compiled.
     */
    public static int compiledList() {
        return compiling;
    }

    /**
     * Close the list and turn off the cache if a list is still open when the next mesh starts.
     *
     * <p>This means that the game's method threw an exception, and nothing else must be drawn into the list.
     */
    public static void recoverIfInterrupted() {
        if (compiling != 0) {
            fail(new IllegalStateException("item mesh compile did not finish"));
        }
    }

    /**
     * Start compiling a list for these arguments.
     *
     * @return The list, or 0 if none could be created.
     */
    public static int begin(float maxU, float minV, float minU, float maxV, int width, int height, float thickness) {
        return begin(maxU, minV, minU, maxV, width, height, thickness, 0);
    }

    /**
     * Works like {@link #begin}, but reduces the quads to a grid if there is one. See {@link #glintStrips}.
     */
    public static int begin(float maxU, float minV, float minU, float maxV, int width, int height, float thickness, int grid) {
        if (!enabled || compiling != 0) {
            return 0;
        }
        if (LISTS.size() >= LIMIT) {
            clear();
        }
        int list = GL11.glGenLists(1);
        if (list <= 0) {
            return 0;
        }
        Key key = new Key();
        key.set(maxU, minV, minU, maxV, width, height, thickness, grid);
        LISTS.put(key, list);
        GL11.glNewList(list, GL11.GL_COMPILE);
        compiling = list;
        compilingGrid = grid;
        return list;
    }

    /**
     * End the list started by {@link #begin}.
     */
    public static void end() {
        compiling = 0;
        compilingGrid = 0;
        GL11.glEndList();
    }

    /**
     * Turn the cache off for this session after a failure and delete its lists.
     */
    public static void fail(Throwable t) {
        if (compiling != 0) {
            compiling = 0;
            compilingGrid = 0;
            try {
                GL11.glEndList();
            } catch (Throwable ignored) {
            }
        }
        enabled = false;
        clear();
        BakePlus.report("item mesh", t);
    }

    private static void clear() {
        for (Integer list : LISTS.values()) {
            try {
                GL11.glDeleteLists(list, 1);
            } catch (Throwable ignored) {
            }
        }
        LISTS.clear();
    }

    private static final class Key {
        private int maxU;
        private int minV;
        private int minU;
        private int maxV;
        private int width;
        private int height;
        private int thickness;
        private int grid;
        private int hash;

        void set(float maxU, float minV, float minU, float maxV, int width, int height, float thickness, int grid) {
            this.maxU = Float.floatToIntBits(maxU);
            this.minV = Float.floatToIntBits(minV);
            this.minU = Float.floatToIntBits(minU);
            this.maxV = Float.floatToIntBits(maxV);
            this.width = width;
            this.height = height;
            this.thickness = Float.floatToIntBits(thickness);
            this.grid = grid;
            int h = this.maxU;
            h = 31 * h + this.minV;
            h = 31 * h + this.minU;
            h = 31 * h + this.maxV;
            h = 31 * h + width;
            h = 31 * h + height;
            h = 31 * h + grid;
            this.hash = 31 * h + this.thickness;
        }

        @Override
        public int hashCode() {
            return hash;
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Key)) {
                return false;
            }
            Key k = (Key) other;
            return maxU == k.maxU && minV == k.minV && minU == k.minU && maxV == k.maxV && width == k.width
                    && height == k.height && thickness == k.thickness && grid == k.grid;
        }
    }
}
