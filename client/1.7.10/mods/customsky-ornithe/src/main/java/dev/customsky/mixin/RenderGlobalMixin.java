package dev.customsky.mixin;

import dev.customsky.CustomSky;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import dev.sapphire.compat.GlStateManager;
import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.util.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Draws the custom sky.
 *
 * <p>On 1.7.10, renderSky also has the End branch, whose calls come first. The first glPushMatrix is the loop of the End's
 * cube, followed by the sunrise and then the sun and moon. The first bindTexture is the End sky, followed by the sun
 * and the moon.
 */
@Mixin(RenderGlobal.class)
public abstract class RenderGlobalMixin {
    /**
     * Draw the layers right before the sun and moon, which stay on top of them.
     */
    @Inject(method = "renderSky(F)V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL11;glPushMatrix()V", ordinal = 2, remap = false))
    private void customsky$layers(float partialTicks, CallbackInfo ci) {
        if (!CustomSky.active()) return;
        CustomSky.render(partialTicks);
        GlStateManager.tryBlendFuncSeparate(770, 1, 1, 0);
    }

    @Redirect(method = "renderSky(F)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/texture/TextureManager;bindTexture(Lnet/minecraft/util/ResourceLocation;)V", ordinal = 1))
    private void customsky$sun(TextureManager textures, ResourceLocation location) {
        textures.bindTexture(CustomSky.celestial(location, true));
    }

    @Redirect(method = "renderSky(F)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/texture/TextureManager;bindTexture(Lnet/minecraft/util/ResourceLocation;)V", ordinal = 2))
    private void customsky$moon(TextureManager textures, ResourceLocation location) {
        textures.bindTexture(CustomSky.celestial(location, false));
    }

    /**
     * Hide the stars, as the sky of a pack has its own.
     */
    @Redirect(method = "renderSky(F)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/WorldClient;getStarBrightness(F)F"))
    private float customsky$stars(WorldClient world, float partialTicks) {
        return CustomSky.active() ? 0.0F : world.getStarBrightness(partialTicks);
    }

    /**
     * Replace the whole End sky if the pack has one.
     */
    @Inject(method = "renderSky(F)V", at = @At("HEAD"), cancellable = true)
    private void customsky$end(float partialTicks, CallbackInfo ci) {
        WorldClient world = Minecraft.getMinecraft().theWorld;
        if (world == null || world.provider.dimensionId != 1 || !CustomSky.active()) return;
        GlStateManager.disableFog();
        GlStateManager.disableAlpha();
        RenderHelper.disableStandardItemLighting();
        GlStateManager.depthMask(false);
        CustomSky.render(partialTicks);
        GlStateManager.depthMask(true);
        GlStateManager.enableTexture2D();
        GlStateManager.enableAlpha();
        ci.cancel();
    }
}
