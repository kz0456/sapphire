package dev.fastpacks.gui;

import dev.fastpacks.FastPacks;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.font.FontRenderContext;
import java.awt.geom.Area;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;

/**
 * Smooth text and rounded shapes for the switches. Each one is drawn once with Java2D at the screen's real
 * pixel size (anti-aliased, a quarter-pixel grid for its position) and kept as a small texture, so it lands on whole
 * screen pixels.
 */
final class SmoothDraw {
    /**
     * The ascender of Roboto.
     *
     * <p>Text positions refer to the top of this line.
     */
    private static final float ASCENT = 1900f / 2048f;
    private static final FontRenderContext METRICS = new FontRenderContext(null, true, true);
    private static final int MAX_CACHED = 160;
    private static Font light, bold, language;
    private static String loadedFor;

    private static final Map<String, Raster> CACHE = new LinkedHashMap<String, Raster>(64, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Raster> eldest) {
            if (size() <= MAX_CACHED) return false;
            Minecraft.getMinecraft().getTextureManager().deleteTexture(eldest.getValue().texture);
            return true;
        }
    };

    private SmoothDraw() {}

    private interface Painter {
        /**
         * Paint with the anchor at (0, 0) in screen pixels. The bounds come from {@link #box}.
         */
        void paint(Graphics2D g, int scale);

        /**
         * Returns the left, top, right and bottom around the anchor in screen pixels.
         */
        float[] box(int scale);
    }

    private static final class Raster {
        final ResourceLocation texture;
        final int left, top, width, height;
        Raster(ResourceLocation texture, int left, int top, int width, int height) {
            this.texture = texture; this.left = left; this.top = top; this.width = width; this.height = height;
        }
    }

    static Font light() { if (light == null) light = load("Roboto-Light.ttf", Font.PLAIN); return light; }
    static Font bold() { if (bold == null) bold = load("Roboto-Bold.ttf", Font.BOLD); return bold; }

    private static Font language() {
        String now = dev.sapphire.text.T.language();
        if (now.equals(loadedFor)) return language;
        loadedFor = now;
        try (InputStream in = SmoothDraw.class.getResourceAsStream("/assets/sapphire/ui/font/" + now + "-r.ttf")) {
            language = in == null ? new Font("SansSerif", Font.PLAIN, 1) : Font.createFont(Font.TRUETYPE_FONT, in);
        } catch (Throwable error) {
            FastPacks.reportOnce("font " + now, error);
            language = new Font("SansSerif", Font.PLAIN, 1);
        }
        return language;
    }

    private static Font load(String file, int fallbackStyle) {
        try (InputStream in = SmoothDraw.class.getResourceAsStream("/assets/fastpacks/font/" + file)) {
            if (in != null) return Font.createFont(Font.TRUETYPE_FONT, in);
        } catch (Throwable error) {
            FastPacks.reportOnce("font " + file, error);
        }
        return new Font("SansSerif", fallbackStyle, 1);
    }

    /**
     * Returns the outline of a line starting at (0, {@code baseline}).
     *
     * <p>Roboto has no Japanese, Korean or Chinese letters, and the fonts for those have nothing else, not even a space.
     */
    private static java.awt.geom.Path2D outline(Font font, float size, String text, float baseline, float[] width) {
        java.awt.geom.Path2D line = new java.awt.geom.Path2D.Float();
        float x = 0;
        for (int from = 0, to; from < text.length(); from = to) {
            boolean own = font.canDisplay(text.charAt(from));
            for (to = from + 1; to < text.length() && font.canDisplay(text.charAt(to)) == own; ) to++;
            java.awt.font.GlyphVector letters = (own ? font : language()).deriveFont(size).createGlyphVector(METRICS, text.substring(from, to));
            line.append(letters.getOutline(x, baseline), false);
            x += letters.getLogicalBounds().getWidth();
        }
        width[0] = x;
        return line;
    }

    static float width(Font font, float size, String text) {
        float[] width = new float[1];
        outline(font, size, text, 0, width);
        return width[0];
    }

    /**
     * Returns where the visible letters start and end, relative to the start of the text.
     */
    static float[] ink(Font font, float size, String text) {
        java.awt.geom.Rectangle2D box = outline(font, size, text, 0, new float[1]).getBounds2D();
        return new float[] {(float) box.getMinX(), (float) box.getMaxX()};
    }

    /**
     * Draw text with its top left at (x, y) in GUI units, or its top center if {@code centred}.
     */
    static void text(final Font font, final float size, final String text, float x, float y, int argb, final boolean centred) {
        draw("t|" + font.getFontName() + "|" + dev.sapphire.text.T.language() + "|" + size + "|" + centred + "|" + text, x, y, argb, new Painter() {
            @Override public void paint(Graphics2D g, int scale) {
                // Java2D rounds text to whole pixels, while outlines keep the exact position between pixels
                float[] w = new float[1];
                java.awt.geom.Path2D line = outline(font, size * scale, text, ASCENT * size * scale, w);
                if (centred) line.transform(java.awt.geom.AffineTransform.getTranslateInstance(-w[0] / 2, 0));
                g.fill(line);
            }
            @Override public float[] box(int scale) {
                float w = width(font, size * scale, text), h = size * scale;
                float left = centred ? -w / 2 : 0;
                return new float[] {left - 2, -2, left + w + 2, h * 1.3f + 2};
            }
        });
    }

    /**
     * Draw a filled rounded rectangle, or only its outer {@code ring} GUI units if {@code ring > 0}.
     */
    static void roundRect(final float x, final float y, final float w, final float h, final float radius, final float ring, int argb) {
        draw("r|" + w + "|" + h + "|" + radius + "|" + ring, x, y, argb, new Painter() {
            @Override public void paint(Graphics2D g, int scale) {
                float s = scale;
                Area shape = new Area(new RoundRectangle2D.Float(0, 0, w * s, h * s, 2 * radius * s, 2 * radius * s));
                if (ring > 0) {
                    float inner = Math.max(0, radius - ring);
                    shape.subtract(new Area(new RoundRectangle2D.Float(ring * s, ring * s, (w - 2 * ring) * s, (h - 2 * ring) * s,
                            2 * inner * s, 2 * inner * s)));
                }
                g.fill(shape);
            }
            @Override public float[] box(int scale) { return new float[] {-1, -1, w * scale + 1, h * scale + 1}; }
        });
    }

    /**
     * Draw a softened square standing on its tip around (cx, cy).
     *
     * @param half Half the length of its side.
     * @param degrees How far it is turned.
     */
    static void gem(float cx, float cy, final float half, final int degrees, int argb) {
        draw("g|" + half + "|" + degrees, cx, cy, argb, new Painter() {
            @Override public void paint(Graphics2D g, int scale) {
                float side = half * scale, arc = side * 0.8f;
                g.rotate(Math.toRadians(degrees + 45));
                g.fill(new RoundRectangle2D.Float(-side, -side, 2 * side, 2 * side, arc, arc));
            }
            @Override public float[] box(int scale) { float b = half * 1.45f * scale + 1; return new float[] {-b, -b, b, b}; }
        });
    }

    /**
     * A plain rectangle at GUI coordinates that may be fractional.
     */
    static void rect(float x1, float y1, float x2, float y2, int argb) {
        Gl.beginBlend(false);
        Gl.color(argb);
        GL11.glBegin(GL11.GL_QUADS);
        GL11.glVertex2f(x1, y2);
        GL11.glVertex2f(x2, y2);
        GL11.glVertex2f(x2, y1);
        GL11.glVertex2f(x1, y1);
        GL11.glEnd();
        Gl.endBlend();
    }

    private static void draw(String key, float x, float y, int argb, Painter painter) {
        Minecraft mc = Minecraft.getMinecraft();
        int scale = Gl.scale(mc);
        double px = x * scale, py = y * scale;
        int ax = (int) Math.floor(px), ay = (int) Math.floor(py);
        int qx = (int) Math.round((px - ax) * 4), qy = (int) Math.round((py - ay) * 4);
        if (qx == 4) { ax++; qx = 0; }
        if (qy == 4) { ay++; qy = 0; }
        String full = key + "|" + scale + "|" + qx + "|" + qy;
        Raster raster = CACHE.get(full);
        if (raster == null) {
            raster = rasterize(mc, painter, scale, qx / 4f, qy / 4f);
            if (raster == null) return;
            CACHE.put(full, raster);
        }
        mc.getTextureManager().bindTexture(raster.texture);
        Gl.beginBlend(true);
        Gl.color(argb);
        float left = (ax + raster.left) / (float) scale, top = (ay + raster.top) / (float) scale;
        float right = left + raster.width / (float) scale, bottom = top + raster.height / (float) scale;
        GL11.glBegin(GL11.GL_QUADS);
        GL11.glTexCoord2f(0, 1); GL11.glVertex2f(left, bottom);
        GL11.glTexCoord2f(1, 1); GL11.glVertex2f(right, bottom);
        GL11.glTexCoord2f(1, 0); GL11.glVertex2f(right, top);
        GL11.glTexCoord2f(0, 0); GL11.glVertex2f(left, top);
        GL11.glEnd();
        Gl.endBlend();
    }

    private static Raster rasterize(Minecraft mc, Painter painter, int scale, float fx, float fy) {
        try {
            float[] box = painter.box(scale);
            int left = (int) Math.floor(box[0] + fx), top = (int) Math.floor(box[1] + fy);
            int width = Math.max(1, (int) Math.ceil(box[2] + fx) - left), height = Math.max(1, (int) Math.ceil(box[3] + fy) - top);
            BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = image.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.setColor(java.awt.Color.WHITE);
            g.translate(fx - left, fy - top);
            painter.paint(g, scale);
            g.dispose();
            ResourceLocation id = mc.getTextureManager().getDynamicTextureLocation("fastpacks_smooth", new DynamicTexture(image));
            return new Raster(id, left, top, width, height);
        } catch (Throwable error) {
            FastPacks.reportOnce("smooth draw", error);
            return null;
        }
    }
}
