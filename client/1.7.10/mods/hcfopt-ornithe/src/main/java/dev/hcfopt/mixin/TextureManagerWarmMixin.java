package dev.hcfopt.mixin;

import dev.hcfopt.HcfOptMod;
import dev.hcfopt.TextureWarmer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.util.ResourceLocation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.Map;

/**
 * Starts the texture warmer after each resource reload and notes the textures a world loads lazily.
 */
@Mixin(TextureManager.class)
abstract class TextureManagerWarmMixin {
    @Shadow @Final private Map mapTextureObjects;

    @Inject(method = "onResourceManagerReload", at = @At("HEAD"), require = 0)
    private void hcfopt$reloadStart(IResourceManager resources, CallbackInfo ci) {
        try {
            TextureWarmer.reloadStarting();
        } catch (Throwable t) {
            HcfOptMod.problemOnce("texture warmer reload", t);
        }
    }

    @Inject(method = "onResourceManagerReload", at = @At("TAIL"), require = 0)
    private void hcfopt$reloadEnd(IResourceManager resources, CallbackInfo ci) {
        try {
            TextureWarmer.reloadFinished((TextureManager) (Object) this, new ArrayList<Object>(mapTextureObjects.keySet()));
        } catch (Throwable t) {
            HcfOptMod.problemOnce("texture warmer start", t);
        }
    }

    /**
     * Invoked when bindTexture creates a texture it has not seen yet.
     */
    @Inject(method = "bindTexture", at = @At(value = "NEW", target = "net/minecraft/client/renderer/texture/SimpleTexture"), require = 0)
    private void hcfopt$noteLazy(ResourceLocation location, CallbackInfo ci) {
        try {
            TextureWarmer.noteLazy(Minecraft.getMinecraft(), location);
        } catch (Throwable t) {
            HcfOptMod.problemOnce("texture warmer note", t);
        }
    }
}
