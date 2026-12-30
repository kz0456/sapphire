package dev.customsky.mixin;

import dev.customsky.CustomSky;
import java.util.Iterator;
import java.util.Map;
import net.minecraft.client.renderer.texture.ITextureObject;
import net.minecraft.client.renderer.texture.SimpleTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.util.ResourceLocation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Forgets sky pictures before each resource reload, so that they are loaded again when they are next drawn.
 *
 * <p>The texture manager would otherwise keep the shared missing texture for a picture that is missing during one reload,
 * which leaves a pink and black sky after the pack is turned back on.
 */
@Mixin(value = TextureManager.class, priority = 900)
public abstract class SkyTextureReloadMixin {
    @Shadow @Final private Map<ResourceLocation, ITextureObject> mapTextureObjects;

    @Inject(method = "onResourceManagerReload", at = @At("HEAD"))
    private void customsky$forgetSkies(CallbackInfo ci) {
        Iterator<Map.Entry<ResourceLocation, ITextureObject>> entries = mapTextureObjects.entrySet().iterator();
        while (entries.hasNext()) {
            Map.Entry<ResourceLocation, ITextureObject> entry = entries.next();
            if (!CustomSky.ownsTexture(entry.getKey())) continue;
            // the missing texture is shared by other textures and must never be deleted here
            ITextureObject texture = entry.getValue();
            entries.remove();
            if (texture instanceof SimpleTexture) ((SimpleTexture) texture).deleteGlTexture();
        }
    }
}
