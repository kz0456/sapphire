package dev.sui.render;

import dev.sapphire.replay.ReplayState;
import dev.sui.Sui;
import dev.sui.hud.module.GuiBlurModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiIngameMenu;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.shader.Framebuffer;
import org.lwjgl.opengl.GL11;

/**
 * Blurs the world behind a screen, using a chain of ever smaller framebuffers.
 */
public final class GuiBlur {
    private static final int STEPS = 5;
    private static GuiBlurModule options;
    private static long openedAt;
    private static boolean started;
    private static boolean broken;
    private static final Framebuffer[] chain = new Framebuffer[STEPS];
    private static int chainWidth, chainHeight;

    private GuiBlur() { }

    public static void prepare(Minecraft mc) {
        if (Sui.hud() == null) return;
        options = (GuiBlurModule) Sui.hud().find("Menu Blur");
        if (options == null || !options.enabled() || options.strength.get() <= 0) return;
        Framebuffer main = mc.getFramebuffer();
        rebuild(main.framebufferWidth, main.framebufferHeight);
    }

    public static void restoreBinding(Minecraft mc, int texture) {
        mc.getFramebuffer().bindFramebuffer(true);
        GlStateManager.bindTexture(texture);
    }

    public static void onScreen(GuiScreen screen) {
        if (broken) return;
        try {
            Minecraft mc = Minecraft.getMinecraft();
            if (options == null && Sui.hud() != null) options = (GuiBlurModule) Sui.hud().find("Menu Blur");
            // the editor is beside the replayed world, not in front of it
            boolean want = screen != null && (!ReplayState.active || ReplayState.scene) && mc.theWorld != null && options != null && options.enabled()
                    && options.strength.get() > 0 && eligible(screen);
            if (want == started) return;
            if (want) {
                // another mod's effect is running
                if (mc.entityRenderer.isShaderActive()) return;
                openedAt = ReplayState.nanos();
                started = true;
            } else {
                started = false;
            }
        } catch (Throwable error) {
            stopAfterError(error);
        }
    }

    /**
     * Invoked once per frame right after the world was drawn, before the HUD and the menu.
     */
    public static void afterWorld() {
        Minecraft mc = Minecraft.getMinecraft();
        if (broken || (!started && mc.currentScreen == null)) return;
        try {
            onScreen(mc.currentScreen);
            if (!started) return;
            float fade = Math.min(1f, (ReplayState.nanos() - openedAt) / 125_000_000f);
            float strength = options.strength.get() * fade;
            float sigma = (float) Math.sqrt(2f * strength * (strength + 1f) / 3f);
            blurByScaling(mc, sigma);
        } catch (Throwable error) {
            stopAfterError(error);
        }
    }

    private static void stopAfterError(Throwable error) {
        broken = true;
        started = false;
        try {
            Minecraft.getMinecraft().getFramebuffer().bindFramebuffer(true);
        } finally {
            Sui.reportOnce("GUI blur", error);
        }
    }

    private static void blurByScaling(Minecraft mc, float sigma) {
        Framebuffer main = mc.getFramebuffer();
        int width = main.framebufferWidth, height = main.framebufferHeight;
        if (chain[0] == null || width != chainWidth || height != chainHeight) rebuild(width, height);
        // interpolate the two neighboring sizes, so that the fade and the strength are continuous
        float level = Math.min(STEPS, (float) (Math.log1p(2.0 * sigma) / Math.log(2.0)));
        int count = Math.max(1, (int) Math.ceil(level));
        float fraction = level - (count - 1);
        Framebuffer previous = main;
        for (int step = 0; step < count; step++) {
            copy(previous, chain[step], 1f);
            previous = chain[step];
        }
        for (int step = count - 2; step >= 0; step--) {
            copy(previous, chain[step], step == count - 2 ? fraction : 1f);
            previous = chain[step];
        }
        copy(previous, main, count == 1 ? fraction : 1f);
        GlStateManager.enableAlpha();
        GlStateManager.enableDepth();
        GlStateManager.enableTexture2D();
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
    }

    private static void copy(Framebuffer from, Framebuffer to, float opacity) {
        to.bindFramebuffer(true);
        int width = to.framebufferWidth, height = to.framebufferHeight;
        GlStateManager.disableDepth();
        GlStateManager.depthMask(false);
        GlStateManager.matrixMode(GL11.GL_PROJECTION);
        GlStateManager.loadIdentity();
        GlStateManager.ortho(0.0D, width, height, 0.0D, 1000.0D, 3000.0D);
        GlStateManager.matrixMode(GL11.GL_MODELVIEW);
        GlStateManager.loadIdentity();
        GlStateManager.translate(0.0F, 0.0F, -2000.0F);
        GlStateManager.viewport(0, 0, width, height);
        GlStateManager.enableTexture2D();
        GlStateManager.disableLighting();
        GlStateManager.disableAlpha();
        if (opacity < 1f) {
            GlStateManager.enableBlend();
            GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ZERO, GL11.GL_ONE);
        } else {
            GlStateManager.disableBlend();
        }
        // Framebuffer.framebufferRender does not draw on Vulkan, as it leaves culling on
        GlStateManager.disableCull();
        GlStateManager.color(1.0F, 1.0F, 1.0F, opacity);
        from.bindFramebufferTexture();
        Tessellator tessellator = Tessellator.getInstance();
        WorldRenderer buffer = tessellator.getWorldRenderer();
        buffer.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX);
        buffer.pos(0.0D, height, 0.0D).tex(0.0D, 0.0D).endVertex();
        buffer.pos(width, height, 0.0D).tex(1.0D, 0.0D).endVertex();
        buffer.pos(width, 0.0D, 0.0D).tex(1.0D, 1.0D).endVertex();
        buffer.pos(0.0D, 0.0D, 0.0D).tex(0.0D, 1.0D).endVertex();
        tessellator.draw();
        from.unbindFramebufferTexture();
        GlStateManager.enableCull();
        GlStateManager.depthMask(true);
    }

    private static void rebuild(int width, int height) {
        // a failed allocation must leave the next draw able to build the chain again
        chainWidth = chainHeight = 0;
        for (int step = 0; step < STEPS; step++) {
            if (chain[step] != null) {
                chain[step].deleteFramebuffer();
                chain[step] = null;
            }
            int divide = 2 << step;
            chain[step] = new Framebuffer(Math.max(1, width / divide), Math.max(1, height / divide), false);
            chain[step].setFramebufferFilter(GL11.GL_LINEAR);
        }
        chainWidth = width;
        chainHeight = height;
    }

    private static boolean eligible(GuiScreen screen) {
        if (screen instanceof GuiIngameMenu) return options.pause.get();
        if (screen instanceof GuiContainer) return options.inventory.get();
        return options.clientMenus.get() && screen.getClass().getName().startsWith("dev.sui.");
    }
}
