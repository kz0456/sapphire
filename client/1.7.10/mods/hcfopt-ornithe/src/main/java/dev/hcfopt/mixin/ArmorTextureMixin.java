package dev.hcfopt.mixin;

import dev.hcfopt.ArmorTextures;
import net.minecraft.client.renderer.entity.RenderBiped;
import net.minecraft.item.ItemArmor;
import net.minecraft.util.ResourceLocation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Looks up armor textures without formatting the path every frame (see {@link ArmorTextures}).
 */
@Mixin(RenderBiped.class)
abstract class ArmorTextureMixin {
    @Shadow @Final private static String[] bipedArmorFilenamePrefix;

    @Inject(method = "m_87412186", at = @At("HEAD"), cancellable = true, require = 0)
    private static void hcfopt$cachedArmor(ItemArmor armor, int slot, String overlay, CallbackInfoReturnable<ResourceLocation> cir) {
        ResourceLocation known = ArmorTextures.get(bipedArmorFilenamePrefix[armor.renderIndex], slot == 2 ? 2 : 1, overlay);
        if (known != null) cir.setReturnValue(known);
    }

    @Inject(method = "m_87412186", at = @At("RETURN"), require = 0)
    private static void hcfopt$rememberArmor(ItemArmor armor, int slot, String overlay, CallbackInfoReturnable<ResourceLocation> cir) {
        ArmorTextures.put(bipedArmorFilenamePrefix[armor.renderIndex], slot == 2 ? 2 : 1, overlay, cir.getReturnValue());
    }
}
