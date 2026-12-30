package dev.fastpacks.preview;

import dev.fastpacks.pack.WrappedZips;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.Closeable;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import javax.imageio.ImageIO;

/**
 * Builds a {@link HoverPreview} for 1.7 and 1.8 packs. Every cell takes the pack's own
 * pictures; a cell the pack has nothing for shows the default game's pictures instead, and those do not count towards
 * the resolution. Zips, wrapped zips and folders are read directly. No Minecraft dependencies: safe on a worker thread.
 */
public final class HoverPreviewReader {
    private static final String BLOCKS = "textures/blocks/", ITEMS = "textures/items/";
    private static final String ICONS = "textures/gui/icons.png", PARTICLES = "textures/particle/particles.png";

    /**
     * Larger pictures are scaled down before they become textures, as they are drawn 16 GUI units wide.
     */
    private static final int MAX_PIXELS = 128;

    /**
     * The default pictures by cell.
     *
     * <p>These are read once from the game's jar and shared by every preview.
     */
    private static final Map<Integer, HoverPreview.Item> DEFAULTS = new HashMap<>();
    private static final HoverPreview.Item NONE = new HoverPreview.Layered(new ArrayList<HoverPreview.Image>());

    private HoverPreviewReader() {}

    /**
     * Reads files of a pack or the game's jar by their path below its root, such as "assets/minecraft/sounds.json".
     */
    interface Source extends Closeable {
        /**
         * Returns the file, or null if there is none.
         */
        InputStream open(String path) throws IOException;
        boolean has(String path);
        boolean hasFolder(String path);
        boolean shared();
    }

    /**
     * Returns the cells of the grid, which are a row of gear and a row of blocks, hearts and particles.
     *
     * <p>The first picture of a cycle is shown first.
     */
    private static Cell[] cells() {
        return new Cell[] {
            cycle(ITEMS, "diamond_sword", "iron_sword"),
            cycle(ITEMS, "bow_standby", "bow_pulling_0", "bow_pulling_1", "bow_pulling_2"),
            cycle(ITEMS, "diamond_pickaxe", "iron_pickaxe"),
            cycle(ITEMS, "diamond_chestplate", "iron_helmet", "chainmail_leggings", "gold_boots"),
            single(ITEMS + "apple_golden.png"),
            single(ITEMS + "ender_pearl.png"),
            single(ITEMS + "flint_and_steel.png"),
            cycle(ITEMS, "bucket_water", "bucket_lava", "bucket_empty"),
            cycle(BLOCKS, "stone", "cobblestone"),
            cycle(BLOCKS, "log_oak", "log_spruce", "log_birch", "log_jungle", "log_acacia"),
            cycle(BLOCKS, "planks_oak", "planks_spruce", "planks_birch", "planks_jungle", "planks_acacia"),
            cycle(BLOCKS, "diamond_ore", "coal_ore", "iron_ore", "gold_ore", "redstone_ore", "emerald_ore", "lapis_ore"),
            layered(heart(0.0625f, 0.09375f), heart(0.203125f, 0.234375f)),
            layered(heart(0.0625f, 0.09375f), heart(0.23828125f, 0.26953125f)),
            single(new Picture(PARTICLES, 0.0625f, 0.25f, 0.1171875f, 0.3046875f, 9, 9)),
            single(new Picture(PARTICLES, 0.125f, 0.25f, 0.1796875f, 0.3046875f, 9, 9)),
        };
    }

    public static HoverPreview read(File pack) throws IOException {
        try (Source source = open(pack)) {
            boolean sounds = source.hasFolder("assets/minecraft/sounds/") || source.has("assets/minecraft/sounds.json");
            boolean lightmap = source.has("assets/minecraft/mcpatcher/lightmap/world0.png")
                    || source.has("assets/minecraft/optifine/lightmap/world0.png")
                    || source.has("shader/assets/minecraft/shaders/core/lightmap.fsh")
                    || source.has("shader2/assets/minecraft/shaders/core/lightmap.fsh")
                    || source.has("assets/minecraft/shaders/core/lightmap.fsh");
            List<HoverPreview.Item> items = new ArrayList<>();
            Cell[] cells = cells();
            for (int i = 0; i < cells.length; i++) {
                HoverPreview.Item item = cells[i].read(source);
                if (item == null) item = fallback(i, cells[i]);
                // an empty cell keeps its place so that packs can be compared
                items.add(item == null ? NONE : item);
            }
            return new HoverPreview(items, lightmap, sounds);
        }
    }

    private static synchronized HoverPreview.Item fallback(int cell, Cell spec) {
        HoverPreview.Item known = DEFAULTS.get(cell);
        if (known == null) {
            try (Source game = new GameJar()) { known = spec.read(game); } catch (IOException ignored) { known = null; }
            DEFAULTS.put(cell, known == null ? NONE : known);
        }
        return known == NONE ? null : known;
    }

    private interface Cell { HoverPreview.Item read(Source source); }

    private static Cell cycle(final String folder, final String... names) {
        return source -> {
            List<HoverPreview.Image> images = new ArrayList<>();
            for (String name : names) {
                HoverPreview.Image image = new Picture(folder + name + ".png", 0, 0, 1, 1, 12, 12).read(source);
                if (image != null) images.add(image);
            }
            return images.isEmpty() ? null : new HoverPreview.Cycle(images);
        };
    }

    private static Cell single(String path) { return single(new Picture(path, 0, 0, 1, 1, 12, 12)); }
    private static Cell single(final Picture picture) { return picture::read; }

    private static Cell layered(final Picture... pictures) {
        return source -> {
            List<HoverPreview.Image> images = new ArrayList<>();
            for (Picture picture : pictures) {
                HoverPreview.Image image = picture.read(source);
                if (image != null) images.add(image);
            }
            return images.isEmpty() ? null : new HoverPreview.Layered(images);
        };
    }

    /**
     * Returns a heart from the top row of icons.png between two horizontal fractions.
     */
    private static Picture heart(float left, float right) { return new Picture(ICONS, left, 0, right, 0.03125f, 9, 9); }

    /**
     * A part of a texture as fractions of its size, and the slot it is drawn in.
     */
    private static final class Picture {
        final String path;
        final float u0, v0, u1, v1;
        final int targetWidth, targetHeight;

        Picture(String path, float u0, float v0, float u1, float v1, int targetWidth, int targetHeight) {
            this.path = "assets/minecraft/" + path;
            this.u0 = u0; this.v0 = v0; this.u1 = u1; this.v1 = v1;
            this.targetWidth = targetWidth; this.targetHeight = targetHeight;
        }

        HoverPreview.Image read(Source source) {
            BufferedImage image;
            try (InputStream in = source.open(path)) {
                if (in == null) return null;
                image = ImageIO.read(in);
            } catch (IOException | RuntimeException unreadable) {
                return null;
            }
            if (image == null) return null;
            int w = image.getWidth(), h = image.getHeight();
            boolean animated = false;
            // a tall picture with an animation file is a strip of frames, of which the first is shown
            if (w != h && source.has(path + ".mcmeta")) {
                animated = true;
                h = Math.min(w, h);
            }
            int x0 = clamp((int) Math.floor(u0 * w), w), y0 = clamp((int) Math.floor(v0 * h), h);
            int x1 = clamp((int) Math.floor(u1 * w), w) + 1, y1 = clamp((int) Math.floor(v1 * h), h) + 1;
            w = Math.max(1, x1 - x0);
            h = Math.max(1, y1 - y0);
            return new HoverPreview.Image(copy(image, x0, y0, w, h), w, h, animated, source.shared(), targetWidth, targetHeight);
        }

        private static int clamp(int value, int size) { return Math.max(0, Math.min(value, size - 1)); }
    }

    /**
     * Returns the cropped picture as plain ARGB, scaled down to the nearest pixel if it is very large.
     */
    private static BufferedImage copy(BufferedImage image, int x, int y, int w, int h) {
        int big = Math.max(w, h);
        int outW = w, outH = h;
        if (big > MAX_PIXELS) {
            outW = Math.max(1, w * MAX_PIXELS / big);
            outH = Math.max(1, h * MAX_PIXELS / big);
        }
        BufferedImage out = new BufferedImage(outW, outH, BufferedImage.TYPE_INT_ARGB);
        if (outW == w && outH == h) {
            Graphics2D g = out.createGraphics();
            g.drawImage(image.getSubimage(x, y, w, h), 0, 0, null);
            g.dispose();
            return out;
        }
        for (int oy = 0; oy < outH; oy++)
            for (int ox = 0; ox < outW; ox++) out.setRGB(ox, oy, image.getRGB(x + ox * w / outW, y + oy * h / outH));
        return out;
    }

    private static Source open(File pack) throws IOException {
        return pack.isDirectory() ? new Folder(pack) : new Zip(pack);
    }

    private static final class Folder implements Source {
        private final File root;
        Folder(File root) { this.root = root; }
        @Override public InputStream open(String path) throws IOException {
            File f = new File(root, path);
            return f.isFile() ? new FileInputStream(f) : null;
        }
        @Override public boolean has(String path) { return new File(root, path).isFile(); }
        @Override public boolean hasFolder(String path) { return new File(root, path).isDirectory(); }
        @Override public boolean shared() { return false; }
        @Override public void close() { }
    }

    private static final class Zip implements Source {
        private final ZipFile zip;
        private final String root;
        Zip(File file) throws IOException {
            zip = new ZipFile(file);
            root = WrappedZips.findRoot(zip.entries());
        }
        @Override public InputStream open(String path) throws IOException {
            ZipEntry entry = zip.getEntry(root + path);
            return entry == null || entry.isDirectory() ? null : zip.getInputStream(entry);
        }
        @Override public boolean has(String path) {
            ZipEntry entry = zip.getEntry(root + path);
            return entry != null && !entry.isDirectory();
        }
        @Override public boolean hasFolder(String path) {
            String prefix = root + path;
            for (Enumeration<? extends ZipEntry> e = zip.entries(); e.hasMoreElements(); ) {
                if (e.nextElement().getName().startsWith(prefix)) return true;
            }
            return false;
        }
        @Override public boolean shared() { return false; }
        @Override public void close() throws IOException { zip.close(); }
    }

    /**
     * The game's own pictures from its jar on the class path.
     */
    private static final class GameJar implements Source {
        private final ClassLoader loader = HoverPreviewReader.class.getClassLoader();
        @Override public InputStream open(String path) { return loader.getResourceAsStream(path); }
        @Override public boolean has(String path) { return loader.getResource(path) != null; }
        @Override public boolean hasFolder(String path) { return false; }
        @Override public boolean shared() { return true; }
        @Override public void close() { }
    }
}
