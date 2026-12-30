package dev.customcolors.mixin;

import dev.customcolors.cit.Cit;
import dev.customcolors.cit.CitPaths;
import dev.customcolors.cit.CitSprite;
import java.util.Iterator;
import java.util.Map;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.util.ResourceLocation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Reads the custom item rules when the item atlas is built and adds their pictures to it.
 */
@Mixin(TextureMap.class)
public abstract class CcItemAtlasMixin {
    @Shadow
    @Final
    private Map mapRegisteredSprites;
    @Shadow
    @Final
    private int textureType;

    /**
     * Remove the pictures of the last pack first, as 1.7.10 keeps its list of sprites as long as the atlas exists.
     */
    @Inject(method = "loadTextureAtlas", at = @At("HEAD"), require = 0)
    @SuppressWarnings("unchecked")
    private void customcolors$addCustomItems(IResourceManager manager, CallbackInfo ci) {
        if (textureType != 1) {
            return;
        }
        for (Iterator<?> it = mapRegisteredSprites.values().iterator(); it.hasNext();) {
            if (it.next() instanceof CitSprite) {
                it.remove();
            }
        }
        for (String name : Cit.load()) {
            mapRegisteredSprites.put(name, new CitSprite(name));
        }
    }

    /**
     * Return where the file of a custom item is.
     *
     * <p>Its name says this, while the game's own names have no folders.
     */
    @Inject(method = "completeResourceLocation", at = @At("HEAD"), cancellable = true, require = 0)
    private void customcolors$customItemFile(ResourceLocation name, int mipmap, CallbackInfoReturnable<ResourceLocation> cir) {
        if (textureType == 1 && mipmap == 0 && name.getResourcePath().indexOf('/') >= 0) {
            cir.setReturnValue(new ResourceLocation(name.getResourceDomain(), CitPaths.spriteFile(name.getResourcePath())));
        }
    }
}
