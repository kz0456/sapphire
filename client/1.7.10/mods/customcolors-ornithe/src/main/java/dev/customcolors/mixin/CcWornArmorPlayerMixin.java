package dev.customcolors.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.customcolors.cit.Cit;
import net.minecraft.client.renderer.entity.RenderPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Uses the textures of custom armor on players.
 *
 * <p>The second call is the part of leather armor without a color.
 */
@Mixin(RenderPlayer.class)
public abstract class CcWornArmorPlayerMixin {
    @ModifyExpressionValue(method = "shouldRenderPass(Lnet/minecraft/client/entity/AbstractClientPlayer;IF)I", require = 0, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/entity/RenderBiped;m_86043429(Lnet/minecraft/item/ItemArmor;I)Lnet/minecraft/util/ResourceLocation;"))
    private ResourceLocation customcolors$worn(ResourceLocation texture, @Local ItemStack stack) {
        return Cit.worn(stack, texture);
    }

    @ModifyExpressionValue(method = "m_21235788(Lnet/minecraft/client/entity/AbstractClientPlayer;IF)V", require = 0, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/entity/RenderBiped;m_87412186(Lnet/minecraft/item/ItemArmor;ILjava/lang/String;)Lnet/minecraft/util/ResourceLocation;"))
    private ResourceLocation customcolors$wornOverlay(ResourceLocation texture, @Local ItemStack stack) {
        return Cit.worn(stack, texture);
    }
}
