package dev.customcolors.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.customcolors.cit.Cit;
import net.minecraft.client.renderer.entity.layers.LayerArmorBase;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Applies the custom textures of worn armor.
 */
@Mixin(LayerArmorBase.class)
public abstract class CcWornArmorMixin {
    @ModifyExpressionValue(method = "renderLayer", require = 0, at = {
        @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/layers/LayerArmorBase;getArmorResource(Lnet/minecraft/item/ItemArmor;Z)Lnet/minecraft/util/ResourceLocation;"),
        @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/layers/LayerArmorBase;getArmorResource(Lnet/minecraft/item/ItemArmor;ZLjava/lang/String;)Lnet/minecraft/util/ResourceLocation;")})
    private ResourceLocation customcolors$worn(ResourceLocation texture, @Local ItemStack stack) {
        return Cit.worn(stack, texture);
    }
}
