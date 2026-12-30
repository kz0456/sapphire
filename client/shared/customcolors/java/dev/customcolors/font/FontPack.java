package dev.customcolors.font;

import dev.customcolors.Switches;
import dev.customcolors.core.GlyphMeasure;
import dev.customcolors.pack.OwnTextures;
import dev.customcolors.pack.PackAccess;
import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.Properties;
import net.minecraft.util.ResourceLocation;

/**
 * Finds the replacements of a pack for font sheets and unicode pages.
 *
 * <p>A sheet can be in {@code <root>/font/} or an HD one in the place of the game's own.
 */
public final class FontPack {
    private static final ResourceLocation[] PAGES = new ResourceLocation[256];
    private static final boolean[] LOOKED_UP = new boolean[256];
    private static final String[] NO_ROOTS = {};

    private FontPack() {
    }

    /**
     * Forget the unicode pages that were looked up.
     *
     * <p>Called with every resource reload.
     */
    public static void reset() {
        synchronized (PAGES) {
            Arrays.fill(PAGES, null);
            Arrays.fill(LOOKED_UP, false);
        }
    }

    /**
     * Returns the measured HD replacement of a pack for a vanilla sheet, or null to keep vanilla's.
     *
     * <p>The HD fonts setting decides whether the font folders of the pack are used. A sheet in the game's own place is
     * always shown by the game, so it is measured in either case. It would otherwise have a space and advances the pack
     * was not drawn for.
     */
    public static HdFontFace prepare(ResourceLocation original) {
        if (original == null) {
            return null;
        }
        String path = original.getResourcePath();
        String file = path.substring(path.lastIndexOf('/') + 1);
        if (!file.endsWith(".png")) {
            return null;
        }
        String stem = file.substring(0, file.length() - 4);
        String domain = original.getResourceDomain();
        for (String root : Switches.hdFonts() ? PackAccess.ROOTS : NO_ROOTS) {
            ResourceLocation sheet = new ResourceLocation(domain, root + "/font/" + file);
            BufferedImage img = PackAccess.image(sheet);
            if (img == null || img.getWidth() < 16 || img.getHeight() < 16) {
                continue;
            }
            Properties overrides = PackAccess.properties(new ResourceLocation(domain, root + "/font/" + stem + ".properties"));
            float[] advances = GlyphMeasure.advances(PackAccess.pixels(img), img.getWidth(), img.getHeight(), overrides);
            OwnTextures.note(sheet);
            return new HdFontFace(sheet, advances);
        }
        return inPlace(original, path.substring(0, path.length() - 4) + ".properties");
    }

    /**
     * Returns the measured sheet of a pack in the place of the game's own (textures/font), or null for the game's own
     * sheet.
     *
     * <p>This applies if it is larger than the game's or has a property file with advances next to it. The game still
     * draws the glyphs in whole units.
     */
    private static HdFontFace inPlace(ResourceLocation original, String propertiesPath) {
        BufferedImage img = PackAccess.image(original);
        if (img == null || img.getWidth() < 16 || img.getHeight() < 16) {
            return null;
        }
        Properties overrides = PackAccess.properties(new ResourceLocation(original.getResourceDomain(), propertiesPath));
        if (!GlyphMeasure.measuredInPlace(img.getWidth(), overrides)) {
            return null;
        }
        float[] advances = GlyphMeasure.advances(PackAccess.pixels(img), img.getWidth(), img.getHeight(), overrides);
        return new HdFontFace(original, advances, true);
    }

    /**
     * Returns the pack's version of a unicode page, or null for vanilla's.
     *
     * <p>This is looked up once per reload.
     */
    public static ResourceLocation unicodePage(int page) {
        if (page < 0 || page > 255) {
            return null;
        }
        synchronized (PAGES) {
            if (LOOKED_UP[page]) {
                return PAGES[page];
            }
            LOOKED_UP[page] = true;
            if (!Switches.hdFonts()) {
                return null;
            }
            String file = String.format("font/unicode_page_%02x.png", page);
            for (String root : PackAccess.ROOTS) {
                ResourceLocation loc = PackAccess.at(root + "/" + file);
                if (PackAccess.exists(loc)) {
                    PAGES[page] = loc;
                    OwnTextures.note(loc);
                    return loc;
                }
            }
            return null;
        }
    }

    public static int pageCount() {
        int n = 0;
        synchronized (PAGES) {
            for (ResourceLocation p : PAGES) {
                if (p != null) {
                    n++;
                }
            }
        }
        return n;
    }
}
