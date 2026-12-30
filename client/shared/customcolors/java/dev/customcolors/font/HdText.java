package dev.customcolors.font;

import dev.customcolors.core.GlyphTable;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Draws and measures text with an HD font sheet, and handles spaces that do not break a line.
 */
public final class HdText {
    /**
     * U+202F, which newer versions of Java put into formatted times such as "8:56 AM".
     */
    public static final char NARROW_SPACE = ' ';

    /**
     * U+00A0, which French puts before its punctuation. The game has no width for either.
     */
    public static final char HARD_SPACE = '\u00a0';

    private HdText() {
    }

    /**
     * Whether a character is drawn as a plain space.
     */
    public static boolean isSpace(char c) {
        return c == ' ' || c == HARD_SPACE || c == NARROW_SPACE;
    }

    /**
     * Returns the text with only plain spaces. This is the same instance if there is nothing to replace.
     */
    public static String plainSpaces(String text) {
        if (text == null || text.indexOf(NARROW_SPACE) < 0 && text.indexOf(HARD_SPACE) < 0) {
            return text;
        }
        return text.replace(NARROW_SPACE, ' ').replace(HARD_SPACE, ' ');
    }

    /**
     * Draw a glyph of a sheet across its whole advance, like vanilla does for its default glyphs.
     *
     * @return The advance, which can be fractional.
     */
    public static float drawGlyph(TextureManager textures, ResourceLocation sheet, int cell, boolean italic, float x,
                                  float y, float advance) {
        textures.bindTexture(sheet);
        float u = (cell % 16) * 8.0F;
        float v = (cell / 16) * 8.0F;
        float slant = italic ? 1.0F : 0.0F;
        float w = Math.min(advance, 8.0F) - 0.01F;
        GL11.glBegin(GL11.GL_TRIANGLE_STRIP);
        GL11.glTexCoord2f(u / 128.0F, v / 128.0F);
        GL11.glVertex3f(x + slant, y, 0.0F);
        GL11.glTexCoord2f(u / 128.0F, (v + 7.99F) / 128.0F);
        GL11.glVertex3f(x - slant, y + 7.99F, 0.0F);
        GL11.glTexCoord2f((u + w) / 128.0F, v / 128.0F);
        GL11.glVertex3f(x + w + slant, y, 0.0F);
        GL11.glTexCoord2f((u + w) / 128.0F, (v + 7.99F) / 128.0F);
        GL11.glVertex3f(x + w - slant, y + 7.99F, 0.0F);
        GL11.glEnd();
        return advance;
    }

    /**
     * The HD glyphs of a run of text, drawn together with one draw per run of the same color instead of one per glyph.
     *
     * <p>The font renderer flushes this before every change of color, before drawing without textures (underline,
     * strikethrough) and at the end of each string. The corners are the same as in {@link #drawGlyph}.
     */
    public static final class Batch {
        /**
         * The bytes per vertex for Astatine, which are the position and texture coordinates as floats.
         */
        private static final int VERTEX_BYTES = 20;
        private static final MethodHandle DRAW_POSITION_TEX = astatineDraw();

        private static final int GLYPH_BYTES = 4 * VERTEX_BYTES;
        private int glyphs;
        private ResourceLocation sheet;
        private ByteBuffer vertices;

        /**
         * Add a glyph of a sheet across its whole advance, like {@link #drawGlyph}.
         *
         * @return The advance.
         */
        public float add(TextureManager textures, ResourceLocation sheet, int cell, boolean italic, float x, float y,
                         float advance) {
            if (sheet != this.sheet) {
                flush(textures);
                this.sheet = sheet;
            }
            float u = (cell % 16) * 8.0F;
            float v = (cell / 16) * 8.0F;
            float slant = italic ? 1.0F : 0.0F;
            float w = Math.min(advance, 8.0F) - 0.01F;
            float u0 = u / 128.0F;
            float u1 = (u + w) / 128.0F;
            float v0 = v / 128.0F;
            float v1 = (v + 7.99F) / 128.0F;
            // write the position and texture coordinates once, directly in the layout the renderer uses
            int at = glyphs * GLYPH_BYTES;
            ByteBuffer out = vertices;
            if (out == null || at == out.capacity()) {
                out = grow();
            }
            // the order of drawGlyph's strip, which is top left, bottom left, bottom right, top right
            vertex(out, at, x + slant, y, u0, v0);
            vertex(out, at + VERTEX_BYTES, x - slant, y + 7.99F, u0, v1);
            vertex(out, at + 2 * VERTEX_BYTES, x + w - slant, y + 7.99F, u1, v1);
            vertex(out, at + 3 * VERTEX_BYTES, x + w + slant, y, u1, v0);
            glyphs++;
            return advance;
        }

        private ByteBuffer grow() {
            ByteBuffer next = ByteBuffer.allocateDirect(vertices == null ? 64 * GLYPH_BYTES : vertices.capacity() * 2)
                    .order(ByteOrder.nativeOrder());
            if (vertices != null) {
                // this only grows when every slot is in use
                next.put(vertices);
                next.clear();
            }
            vertices = next;
            return next;
        }

        private static void vertex(ByteBuffer out, int at, float x, float y, float u, float v) {
            out.putFloat(at, x);
            out.putFloat(at + 4, y);
            out.putFloat(at + 8, 0.0F);
            out.putFloat(at + 12, u);
            out.putFloat(at + 16, v);
        }

        /**
         * Draw the pending glyphs with the current color and their sheet bound.
         */
        public void flush(TextureManager textures) {
            int count = glyphs;
            if (count == 0) {
                return;
            }
            glyphs = 0;
            textures.bindTexture(sheet);
            try {
                DRAW_POSITION_TEX.invokeExact(vertices, count * 4);
            } catch (Throwable t) {
                throw new IllegalStateException("HD text could not be drawn", t);
            }
        }

        /**
         * Drop the pending glyphs of a string that ended abnormally.
         */
        public void discard() {
            glyphs = 0;
        }

        private static MethodHandle astatineDraw() {
            try {
                Class<?> compat = Class.forName("yt.ren.astatine.compat.GLCompat", false, HdText.class.getClassLoader());
                return MethodHandles.publicLookup().findStatic(compat, "drawPositionTex",
                        MethodType.methodType(void.class, ByteBuffer.class, int.class));
            } catch (ReflectiveOperationException error) {
                throw new ExceptionInInitializerError(error);
            }
        }
    }

    /**
     * Returns the width of a string as it is drawn with the HD font.
     *
     * <p>The fractional advances are added up with one extra unit per visible character while bold, and the result is
     * rounded to the nearest unit. Formatting codes have no width.
     */
    public static int width(FontRenderer font, HdFontFace face, String text) {
        if (text == null) {
            return 0;
        }
        float total = 0.0F;
        boolean bold = false;
        int n = text.length();
        for (int i = 0; i < n; i++) {
            char c = text.charAt(i);
            if (c == '§') {
                if (i + 1 < n) {
                    char code = Character.toLowerCase(text.charAt(++i));
                    if (code == 'l') {
                        bold = true;
                    } else if (code == 'r' || (code >= '0' && code <= '9') || (code >= 'a' && code <= 'f')) {
                        bold = false;
                    }
                }
                continue;
            }
            float advance;
            if (isSpace(c)) {
                advance = face.space;
            } else {
                int cell = c == 0 ? -1 : GlyphTable.cellOf(c);
                advance = cell >= 0 ? face.advance(cell) : Math.max(0, font.getCharWidth(c));
            }
            total += advance;
            if (bold && advance > 0.0F) {
                total += 1.0F;
            }
        }
        return Math.round(total);
    }
}
