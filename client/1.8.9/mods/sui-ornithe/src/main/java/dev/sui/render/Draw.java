package dev.sui.render;

import dev.sui.sapphire.Gfx;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;

public final class Draw {
    public static void rect(float left, float top, float right, float bottom, int color) {
        float x0 = (int) Math.min(left, right), y0 = (int) Math.min(top, bottom);
        float x1 = (int) Math.ceil(Math.max(left, right)), y1 = (int) Math.ceil(Math.max(top, bottom));
        // like the game's own, which would cut holes in the cached HUD picture
        GlStateManager.enableBlend();
        GlStateManager.disableTexture2D();
        Gfx.blendOver();
        GlStateManager.color((color>>>16&255)/255f, (color>>>8&255)/255f, (color&255)/255f, (color>>>24&255)/255f);
        WorldRenderer wr = Tessellator.getInstance().getWorldRenderer();
        wr.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION);
        wr.pos(x0, y1, 0).endVertex();
        wr.pos(x1, y1, 0).endVertex();
        wr.pos(x1, y0, 0).endVertex();
        wr.pos(x0, y0, 0).endVertex();
        Tessellator.getInstance().draw();
        GlStateManager.enableTexture2D();
        GlStateManager.disableBlend();
    }

    public static void rounded(float left, float top, float right, float bottom, float radius, int color) {
        float r = Math.max(0, Math.min(radius, Math.min((right-left)/2, (bottom-top)/2)));
        if (r < .75f) { rect(left, top, right, bottom, color); return; }
        float pixels = dev.sui.font.SapphireFontRenderer.hudPixels;
        if (pixels > 0) { smooth(left, top, right, bottom, r, color, .5f / pixels); return; }
        // one convex triangle fan around the center of the box, in a single draw call
        int stride = stride(r);
        float cxl = left + r, cxr = right - r, cyt = top + r, cyb = bottom - r;
        GlStateManager.disableTexture2D();
        GlStateManager.enableBlend();
        Gfx.blendOver();
        GlStateManager.color((color>>>16&255)/255f, (color>>>8&255)/255f, (color&255)/255f, (color>>>24&255)/255f);
        if (listsOk) {
            try {
                // the shape only depends on size and radius, so it is compiled into a display list and replayed at
                // (left, top)
                float w = right - left, h = bottom - top;
                PROBE.set(w, h, r, stride);
                Integer id = LISTS.get(PROBE);
                if (id == null) {
                    int fresh = GL11.glGenLists(1);
                    GL11.glNewList(fresh, GL11.GL_COMPILE);
                    try { geometry(0, 0, w, h, r, stride); } finally { GL11.glEndList(); }
                    id = fresh;
                    if (LISTS.size() >= 256) {
                        for (Integer stale : LISTS.values()) GL11.glDeleteLists(stale, 1);
                        LISTS.clear();
                    }
                    LISTS.put(new ShapeKey(w, h, r, stride), id);
                }
                GlStateManager.pushMatrix();
                GlStateManager.translate(left, top, 0);
                GL11.glCallList(id);
                GlStateManager.popMatrix();
                GlStateManager.enableTexture2D();
                GlStateManager.color(1,1,1,1);
                return;
            } catch (Throwable error) {
                listsOk = false;
                dev.sui.Sui.reportOnce("shape display lists (switched to immediate drawing)", error);
            }
        }
        geometry(left, top, right, bottom, r, stride);
        GlStateManager.enableTexture2D();
        GlStateManager.color(1,1,1,1);
    }

    /**
     * Draws a rounded box of the HUD with antialiased edges.
     *
     * <p>The fade is centered on the edge, which keeps straight edges on whole pixels sharp.
     *
     * @param half Half a device pixel.
     */
    private static void smooth(float left, float top, float right, float bottom, float r, int color, float half) {
        ring(left + half, top + half, right - half, bottom - half, Math.max(0, r - half), INNER);
        ring(left - half, top - half, right + half, bottom + half, r + half, OUTER);
        int red = color >>> 16 & 255, green = color >>> 8 & 255, blue = color & 255, alpha = color >>> 24;
        float cx = (left + right) / 2, cy = (top + bottom) / 2;
        GlStateManager.disableTexture2D();
        GlStateManager.enableBlend();
        GlStateManager.disableAlpha();
        Gfx.blendOver();
        GlStateManager.shadeModel(7425);
        WorldRenderer wr = Tessellator.getInstance().getWorldRenderer();
        wr.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
        int n = INNER.length;
        for (int i = 0; i < n; i += 2) {
            int j = (i + 2) % n;
            wr.pos(cx, cy, 0).color(red, green, blue, alpha).endVertex();
            wr.pos(INNER[j], INNER[j+1], 0).color(red, green, blue, alpha).endVertex();
            wr.pos(INNER[i], INNER[i+1], 0).color(red, green, blue, alpha).endVertex();
            wr.pos(INNER[i], INNER[i+1], 0).color(red, green, blue, alpha).endVertex();
            wr.pos(INNER[i], INNER[i+1], 0).color(red, green, blue, alpha).endVertex();
            wr.pos(INNER[j], INNER[j+1], 0).color(red, green, blue, alpha).endVertex();
            wr.pos(OUTER[j], OUTER[j+1], 0).color(red, green, blue, 0).endVertex();
            wr.pos(OUTER[i], OUTER[i+1], 0).color(red, green, blue, 0).endVertex();
        }
        Tessellator.getInstance().draw();
        GlStateManager.shadeModel(7424);
        GlStateManager.enableAlpha();
        GlStateManager.enableTexture2D();
        GlStateManager.color(1,1,1,1);
    }

    /**
     * Returns how many of the steps of a corner {@link #rounded} skips at a time.
     */
    static int stride(float r) {
        if (dev.sui.font.SapphireFontRenderer.hudPixels > 0) return 1;
        return r <= 2.5f ? 3 : r <= 5f ? 2 : 1;
    }

    private static boolean listsOk = true;
    private static final ShapeKey PROBE = new ShapeKey(0, 0, 0, 1);
    private static final java.util.HashMap<ShapeKey, Integer> LISTS = new java.util.HashMap<ShapeKey, Integer>();

    private static final class ShapeKey {
        float w, h, r;
        int stride;
        ShapeKey(float w, float h, float r, int stride) { set(w, h, r, stride); }
        void set(float w, float h, float r, int stride) { this.w = w; this.h = h; this.r = r; this.stride = stride; }
        @Override public int hashCode() { return (Float.floatToIntBits(w) * 31 + Float.floatToIntBits(h)) * 31 + Float.floatToIntBits(r); }
        @Override public boolean equals(Object o) {
            if (!(o instanceof ShapeKey)) return false;
            ShapeKey k = (ShapeKey) o;
            return k.w == w && k.h == h && k.r == r && k.stride == stride;
        }
    }

    /**
     * Draws the fan of a rounded box.
     *
     * <p>Only positions are written, so the caller must set the color and blend state.
     */
    private static void geometry(float left, float top, float right, float bottom, float r, int stride) {
        float cxl = left + r, cxr = right - r, cyt = top + r, cyb = bottom - r;
        int n = 0;
        for (int k = 0; k <= 6; k += stride) { RING[n++] = cxl - COS[k]*r; RING[n++] = cyt - SIN[k]*r; }
        for (int k = 0; k <= 6; k += stride) { RING[n++] = cxr + SIN[k]*r; RING[n++] = cyt - COS[k]*r; }
        for (int k = 0; k <= 6; k += stride) { RING[n++] = cxr + COS[k]*r; RING[n++] = cyb + SIN[k]*r; }
        for (int k = 0; k <= 6; k += stride) { RING[n++] = cxl - SIN[k]*r; RING[n++] = cyb + COS[k]*r; }
        float cx = (left+right)/2, cy = (top+bottom)/2;
        WorldRenderer wr = Tessellator.getInstance().getWorldRenderer();
        wr.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION);
        for (int i = 0; i < n; i += 2) {
            int j = (i + 2) % n;
            wr.pos(cx, cy, 0).endVertex();
            wr.pos(RING[j], RING[j+1], 0).endVertex();
            wr.pos(RING[i], RING[i+1], 0).endVertex();
            wr.pos(RING[i], RING[i+1], 0).endVertex();
        }
        Tessellator.getInstance().draw();
    }

    /**
     * Draws a rounded outline inside the box, which follows the corners of a rounded fill.
     */
    public static void roundedOutline(float left, float top, float right, float bottom, float radius, float thickness, int color) {
        float r = Math.max(0, Math.min(radius, Math.min((right-left)/2, (bottom-top)/2)));
        float t = Math.max(.5f, thickness), ri = Math.max(0, r - t);
        ring(left, top, right, bottom, r, OUTER);
        ring(left + t, top + t, right - t, bottom - t, ri, INNER);
        GlStateManager.disableTexture2D();
        GlStateManager.enableBlend();
        Gfx.blendOver();
        GlStateManager.color((color>>>16&255)/255f, (color>>>8&255)/255f, (color&255)/255f, (color>>>24&255)/255f);
        WorldRenderer wr = Tessellator.getInstance().getWorldRenderer();
        wr.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION);
        int n = 56;
        for (int i = 0; i < n; i += 2) {
            int j = (i + 2) % n;
            wr.pos(OUTER[i], OUTER[i+1], 0).endVertex();
            wr.pos(INNER[i], INNER[i+1], 0).endVertex();
            wr.pos(INNER[j], INNER[j+1], 0).endVertex();
            wr.pos(OUTER[j], OUTER[j+1], 0).endVertex();
        }
        Tessellator.getInstance().draw();
        GlStateManager.enableTexture2D();
        GlStateManager.color(1,1,1,1);
    }

    /**
     * Writes the 28 corner points of a rounded box, clockwise from the left end of the top left corner.
     */
    private static void ring(float left, float top, float right, float bottom, float r, float[] out) {
        float cxl = left + r, cxr = right - r, cyt = top + r, cyb = bottom - r;
        int n = 0;
        for (int k = 0; k <= 6; k++) { out[n++] = cxl - COS[k]*r; out[n++] = cyt - SIN[k]*r; }
        for (int k = 0; k <= 6; k++) { out[n++] = cxr + SIN[k]*r; out[n++] = cyt - COS[k]*r; }
        for (int k = 0; k <= 6; k++) { out[n++] = cxr + COS[k]*r; out[n++] = cyb + SIN[k]*r; }
        for (int k = 0; k <= 6; k++) { out[n++] = cxl - SIN[k]*r; out[n++] = cyb + COS[k]*r; }
    }

    private static final float[] OUTER = new float[56], INNER = new float[56];
    private static final float[] RING = new float[56];
    private static final float[] COS = new float[7], SIN = new float[7];
    static {
        for (int k = 0; k <= 6; k++) { COS[k] = (float) Math.cos(Math.toRadians(k * 15)); SIN[k] = (float) Math.sin(Math.toRadians(k * 15)); }
    }

    /**
     * Draws a whole texture into the box without snapping it to whole pixels.
     */
    public static void texture(ResourceLocation texture, float x, float y, float w, float h, float alpha) {
        Minecraft.getMinecraft().getTextureManager().bindTexture(texture);
        GlStateManager.enableBlend();
        Gfx.blendOver();
        GlStateManager.color(1, 1, 1, alpha);
        Tessellator tessellator = Tessellator.getInstance();
        WorldRenderer wr = tessellator.getWorldRenderer();
        wr.begin(7, DefaultVertexFormats.POSITION_TEX);
        wr.pos(x, y + h, 0).tex(0, 1).endVertex();
        wr.pos(x + w, y + h, 0).tex(1, 1).endVertex();
        wr.pos(x + w, y, 0).tex(1, 0).endVertex();
        wr.pos(x, y, 0).tex(0, 0).endVertex();
        tessellator.draw();
        GlStateManager.color(1, 1, 1, 1);
    }

    /**
     * Draws a box with a horizontal gradient.
     */
    public static void gradientH(float x1, float y1, float x2, float y2, int left, int right) {
        GlStateManager.disableTexture2D();
        GlStateManager.enableBlend();
        GlStateManager.disableAlpha();
        Gfx.blendOver();
        GlStateManager.shadeModel(7425);
        Tessellator tessellator = Tessellator.getInstance();
        WorldRenderer wr = tessellator.getWorldRenderer();
        wr.begin(7, DefaultVertexFormats.POSITION_COLOR);
        wr.pos(x2, y1, 0).color(right >>> 16 & 255, right >>> 8 & 255, right & 255, right >>> 24 & 255).endVertex();
        wr.pos(x1, y1, 0).color(left >>> 16 & 255, left >>> 8 & 255, left & 255, left >>> 24 & 255).endVertex();
        wr.pos(x1, y2, 0).color(left >>> 16 & 255, left >>> 8 & 255, left & 255, left >>> 24 & 255).endVertex();
        wr.pos(x2, y2, 0).color(right >>> 16 & 255, right >>> 8 & 255, right & 255, right >>> 24 & 255).endVertex();
        tessellator.draw();
        GlStateManager.shadeModel(7424);
        GlStateManager.disableBlend();
        GlStateManager.enableAlpha();
        GlStateManager.enableTexture2D();
    }

    public static int lerpColor(int from, int to, float t) {
        t = Math.max(0, Math.min(1, t));
        int a = (int)((from >>> 24 & 255) + ((to >>> 24 & 255) - (from >>> 24 & 255)) * t);
        int r = (int)((from >>> 16 & 255) + ((to >>> 16 & 255) - (from >>> 16 & 255)) * t);
        int g = (int)((from >>> 8 & 255) + ((to >>> 8 & 255) - (from >>> 8 & 255)) * t);
        int b = (int)((from & 255) + ((to & 255) - (from & 255)) * t);
        return a << 24 | r << 16 | g << 8 | b;
    }

    public static boolean inside(int mx,int my,float x,float y,float w,float h) { return mx>=x&&mx<x+w&&my>=y&&my<y+h; }
    private Draw() { }
}
