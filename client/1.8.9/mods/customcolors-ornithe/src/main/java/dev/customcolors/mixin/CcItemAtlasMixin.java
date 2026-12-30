package dev.customcolors.mixin;

import dev.customcolors.cit.Cit;
import dev.customcolors.cit.CitModels;
import dev.customcolors.cit.CitSprite;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.util.ResourceLocation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Reads the custom item rules when the atlas is built, and adds their pictures to it.
 */
@Mixin(TextureMap.class)
public abstract class CcItemAtlasMixin {
    @Shadow
    @Final
    private Map<String, TextureAtlasSprite> mapRegisteredSprites;

    @Unique
    private Set<String> customcolors$added = Collections.emptySet();

    @Inject(method = "loadTextureAtlas", at = @At("HEAD"), require = 0)
    private void customcolors$addCustomItems(IResourceManager manager, CallbackInfo ci) {
        customcolors$added = Cit.load();
        for (String name : customcolors$added) {
            // the atlas finds files outside textures/ by the start of their name (see Astatine's TextureAtlasMixin)
            String full = new ResourceLocation(name).toString();
            if (!mapRegisteredSprites.containsKey(full)) {
                mapRegisteredSprites.put(full, new CitSprite(full));
            }
        }
    }

    @Inject(method = "loadTextureAtlas", at = @At("RETURN"), require = 0)
    private void customcolors$keepPixels(IResourceManager manager, CallbackInfo ci) {
        CitModels.keep((TextureMap) (Object) this, customcolors$added);
        customcolors$added = Collections.emptySet();
    }
}
