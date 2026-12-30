package dev.hcfopt.mixin;

import dev.hcfopt.ArmorTextures;
import net.minecraft.client.renderer.entity.layers.LayerArmorBase;
import net.minecraft.item.ItemArmor;
import net.minecraft.util.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Looks up armor textures without formatting the path every frame (see {@link ArmorTextures}).
 */
@Mixin(LayerArmorBase.class)
abstract class ArmorTextureMixin {
    @Inject(method = "getArmorResource(Lnet/minecraft/item/ItemArmor;ZLjava/lang/String;)Lnet/minecraft/util/ResourceLocation;",
            at = @At("HEAD"), cancellable = true, require = 0)
    private void hcfopt$cachedArmor(ItemArmor armor, boolean legs, String overlay, CallbackInfoReturnable<ResourceLocation> cir) {
        ResourceLocation known = ArmorTextures.get(armor.getArmorMaterial().getName(), legs ? 2 : 1, overlay);
        if (known != null) cir.setReturnValue(known);
    }

    @Inject(method = "getArmorResource(Lnet/minecraft/item/ItemArmor;ZLjava/lang/String;)Lnet/minecraft/util/ResourceLocation;",
            at = @At("RETURN"), require = 0)
    private void hcfopt$rememberArmor(ItemArmor armor, boolean legs, String overlay, CallbackInfoReturnable<ResourceLocation> cir) {
        ArmorTextures.put(armor.getArmorMaterial().getName(), legs ? 2 : 1, overlay, cir.getReturnValue());
    }
}
