package dev.sui.gui;

import dev.sui.Sui;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.texture.SimpleTexture;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.shader.Framebuffer;
import net.minecraft.util.MathHelper;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.util.glu.Project;

/**
 * Draws the turning panorama of the title screen, also behind Sapphire's other menus while no world is loaded.
 *
 * <p>Shows the chosen {@link MenuBackground}. A new choice is loaded one picture per frame, then fades in over the old
 * one.
 */
public final class MenuPanorama {

    /**
     * The number of slightly turned pictures laid over each other for the blur, and the degrees between them.
     */
    private static final int BLURS = 24;
    private static final float BLUR = 0.36F;

    /**
     * The height of the view in degrees and its tilt above the horizon.
     */
    private static final float LENS = 60, TILT = -4.5F;

    /**
     * The swing of the camera, which glides level from one side of the pagoda to the other and back.
     */
    private static final float SWING = 40, PACE = 1 / 800f, OPENING = 2.3F;

    /**
     * Half a side of the cube, slightly enlarged to hide the crack where two sides meet.
     */
    private static final float SIDE = 1.004f;

    /**
     * The middle of a picture's first and last pixel, past which its other edge would show through.
     */
    private static final float LOW = 0.5f / 512, HIGH = 1 - LOW;

    /**
     * The ticks shown so far.
     *
     * <p>Shared by every screen, so that the view continues where it was.
     */
    private static int ticks;
    private static Framebuffer image;
    private static boolean failed;

    /**
     * How long a new background takes to fade in, in nanoseconds.
     */
    private static final long FADE = 400_000_000L;

    /**
     * The scene that is shown, the one it fades in over and the one being loaded, each null when there is none.
     */
    private static Object shown, leaving, loading;
    private static int loaded;
    private static boolean fading;
    private static long fadeAt;

    private MenuPanorama() {}

    /**
     * Invoked every tick by the screen that shows it.
     */
    public static void tick() { ticks++; }

    /**
     * Draws the panorama over the screen, whose {@code width} and {@code height} are in GUI units.
     */
    public static void draw(int width, int height, float partialTicks) {
        GlStateManager.disableAlpha();
        if (!failed) {
            try { render(width, height, partialTicks); }
            catch (Throwable error) {
                failed = true;
                Sui.reportOnce("menu panorama", error);
                Minecraft mc = Minecraft.getMinecraft();
                mc.getFramebuffer().bindFramebuffer(true);
                GlStateManager.viewport(0, 0, mc.displayWidth, mc.displayHeight);
            }
        }
        if (failed) Gui.drawRect(0, 0, width, height, 0xFF0E0F13);
        GlStateManager.enableAlpha();
    }

    private static void render(int width, int height, float partialTicks) {
        Minecraft mc = Minecraft.getMinecraft();
        Object wanted = MenuBackground.scene();
        // panorama pictures are loaded where they are drawn, which the splash covers when the game opens
        if (shown == null && loading == null && wanted instanceof ResourceLocation[]) shown = wanted;
        if (loading != null && loading != wanted) {
            free(mc, loading);
            loading = null;
        }
        if (!fading && loading == null && wanted != shown) {
            loading = wanted;
            loaded = 0;
        }
        if (loading != null && ready(mc, loading)) {
            leaving = shown;
            shown = loading;
            loading = null;
            fading = true;
            fadeAt = System.nanoTime();
        }
        float fade = 1;
        if (fading) {
            fade = Math.min(1, (System.nanoTime() - fadeAt) / (float) FADE);
            if (fade >= 1) {
                if (leaving != null) free(mc, leaving);
                leaving = null;
                fading = false;
            }
        }
        if (shown == null || fading && leaving == null) Gui.drawRect(0, 0, width, height, 0xFF0E0F13);
        if (leaving != null) scene(mc, width, height, partialTicks, leaving, 1);
        if (shown != null) scene(mc, width, height, partialTicks, shown, fade * fade * (3 - 2 * fade));
    }

    /**
     * Loads the next part of a scene, one picture per frame so that choosing a panorama never stalls one.
     */
    private static boolean ready(Minecraft mc, Object scene) {
        if (scene instanceof MenuMedia) return ((MenuMedia) scene).ready();
        if (loaded == 6) return true;
        ResourceLocation face = ((ResourceLocation[]) scene)[loaded++];
        // binding is not enough, as Minecraft still knows a picture that free() deleted and would show nothing
        mc.getTextureManager().loadTexture(face, new SimpleTexture(face));
        return false;
    }

    private static void free(Minecraft mc, Object scene) {
        if (scene instanceof MenuMedia) ((MenuMedia) scene).free();
        else for (ResourceLocation face : (ResourceLocation[]) scene) mc.getTextureManager().deleteTexture(face);
    }

    private static void scene(Minecraft mc, int width, int height, float partialTicks, Object scene, float alpha) {
        if (scene instanceof MenuMedia) media((MenuMedia) scene, width, height, alpha);
        else layer(mc, width, height, partialTicks, (ResourceLocation[]) scene, alpha);
    }

    /**
     * Draws the player's own picture where they put it, which fills the screen and is cropped evenly at first.
     */
    private static void media(MenuMedia media, int width, int height, float alpha) {
        if (!media.bind()) return;
        float[] box = media.place.box(media.aspect(), width, Math.max(1, height));
        float left = box[0], top = box[1], right = left + box[2], bottom = top + box[3];
        if (left > 0.01F || top > 0.01F || right < width - 0.01F || bottom < height - 0.01F) {
            Gui.drawRect(0, 0, width, height, Math.round(255 * alpha) << 24 | 0x0E0F13);
            media.bind();
        }
        quad(left, top, right, bottom, 0, 1, 1, 0, media.light(), alpha);
    }

    /**
     * Draws the bound texture on a part of the screen, from (left, bottom) to (right, top) of the picture.
     */
    private static void quad(float x0, float y0, float x1, float y1, float left, float bottom, float right, float top, float light,
            float alpha) {
        if (alpha < 1) {
            GlStateManager.enableBlend();
            GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        } else GlStateManager.disableBlend();
        GlStateManager.color(light, light, light, alpha);
        Tessellator tessellator = Tessellator.getInstance();
        WorldRenderer wr = tessellator.getWorldRenderer();
        wr.begin(7, DefaultVertexFormats.POSITION_TEX);
        wr.pos(x0, y1, 0).tex(left, bottom).endVertex();
        wr.pos(x1, y1, 0).tex(right, bottom).endVertex();
        wr.pos(x1, y0, 0).tex(right, top).endVertex();
        wr.pos(x0, y0, 0).tex(left, top).endVertex();
        tessellator.draw();
        GlStateManager.disableBlend();
        GlStateManager.color(1f, 1f, 1f, 1f);
    }

    /**
     * Draws a panorama over the screen at {@code alpha}.
     */
    private static void layer(Minecraft mc, int width, int height, float partialTicks, ResourceLocation[] faces, float alpha) {
        // half the window's pixels are plenty for a blurred picture
        int tall = Math.max(1, Math.min(540, mc.displayHeight / 2)), wide = Math.max(1, tall * mc.displayWidth / Math.max(1, mc.displayHeight));
        if (image == null || image.framebufferWidth != wide || image.framebufferHeight != tall) {
            if (image != null) image.deleteFramebuffer();
            image = new Framebuffer(wide, tall, false);
            image.setFramebufferFilter(9729);
        }
        image.bindFramebuffer(true);
        drawPanorama((float) wide / tall, partialTicks, faces, MenuBackground.needsFilter(faces));
        mc.getFramebuffer().bindFramebuffer(true);
        GlStateManager.viewport(0, 0, mc.displayWidth, mc.displayHeight);
        image.bindFramebufferTexture();
        quad(0, 0, width, height, 0, 0, 1, 1, 1, alpha);
        image.unbindFramebufferTexture();
    }

    private static void drawPanorama(float aspect, float partialTicks, ResourceLocation[] faces, boolean filter) {
        Tessellator tessellator = Tessellator.getInstance();
        WorldRenderer wr = tessellator.getWorldRenderer();
        GlStateManager.matrixMode(5889);
        GlStateManager.pushMatrix();
        GlStateManager.loadIdentity();
        Project.gluPerspective(LENS, aspect, 0.05f, 10f);
        GlStateManager.matrixMode(5888);
        GlStateManager.pushMatrix();
        GlStateManager.loadIdentity();
        GlStateManager.color(1f, 1f, 1f, 1f);
        GlStateManager.rotate(180f, 1f, 0f, 0f);
        GlStateManager.enableBlend();
        GlStateManager.disableAlpha();
        GlStateManager.disableCull();
        GlStateManager.depthMask(false);
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        for (int k = 0; k < BLURS; k++) {
            GlStateManager.pushMatrix();
            // spread evenly over a disc, each a golden angle on from the last
            float far = BLUR * MathHelper.sqrt_float((k + 0.5f) / BLURS), around = k * 2.39996f;
            GlStateManager.rotate(TILT + far * MathHelper.sin(around), 1f, 0f, 0f);
            GlStateManager.rotate(MathHelper.sin((ticks + partialTicks) * PACE + OPENING) * SWING + far * MathHelper.cos(around), 0f, 1f, 0f);
            for (int face = 0; face < 6; face++) {
                GlStateManager.pushMatrix();
                if (face == 1) GlStateManager.rotate(90f, 0f, 1f, 0f);
                if (face == 2) GlStateManager.rotate(180f, 0f, 1f, 0f);
                if (face == 3) GlStateManager.rotate(-90f, 0f, 1f, 0f);
                if (face == 4) GlStateManager.rotate(90f, 1f, 0f, 0f);
                if (face == 5) GlStateManager.rotate(-90f, 1f, 0f, 0f);
                Minecraft.getMinecraft().getTextureManager().bindTexture(faces[face]);
                if (filter) MenuBackground.smooth();
                wr.begin(7, DefaultVertexFormats.POSITION_TEX_COLOR);
                int alpha = 255 / (k + 1);
                wr.pos(-SIDE, -SIDE, 1).tex(LOW, LOW).color(255, 255, 255, alpha).endVertex();
                wr.pos(SIDE, -SIDE, 1).tex(HIGH, LOW).color(255, 255, 255, alpha).endVertex();
                wr.pos(SIDE, SIDE, 1).tex(HIGH, HIGH).color(255, 255, 255, alpha).endVertex();
                wr.pos(-SIDE, SIDE, 1).tex(LOW, HIGH).color(255, 255, 255, alpha).endVertex();
                tessellator.draw();
                GlStateManager.popMatrix();
            }
            GlStateManager.popMatrix();
            GlStateManager.colorMask(true, true, true, false);
        }
        wr.setTranslation(0, 0, 0);
        GlStateManager.colorMask(true, true, true, true);
        GlStateManager.matrixMode(5889);
        GlStateManager.popMatrix();
        GlStateManager.matrixMode(5888);
        GlStateManager.popMatrix();
        GlStateManager.depthMask(true);
        GlStateManager.enableCull();
        GlStateManager.enableDepth();
    }
}
