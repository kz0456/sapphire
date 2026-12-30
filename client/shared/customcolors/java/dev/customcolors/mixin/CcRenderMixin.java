package dev.customcolors.mixin;

import dev.customcolors.CustomColorsMod;
import dev.customcolors.mobs.MobSkins;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.util.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Replaces the texture of the entity being drawn with the alternative chosen for it.
 */
@Mixin(Render.class)
public abstract class CcRenderMixin {
    @ModifyVariable(method = "bindTexture", at = @At("HEAD"), argsOnly = true, require = 0)
    private ResourceLocation customcolors$alternate(ResourceLocation texture) {
        try {
            return MobSkins.swap(texture);
        } catch (Throwable t) {
            CustomColorsMod.reportOnce("random mob skin", t);
            return texture;
        }
    }
}
