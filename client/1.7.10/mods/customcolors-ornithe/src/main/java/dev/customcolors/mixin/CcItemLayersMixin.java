package dev.customcolors.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.customcolors.cit.CitIcons;
import net.minecraft.client.renderer.entity.RenderItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.IIcon;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(RenderItem.class)
public abstract class CcItemLayersMixin {
    @WrapOperation(method = {"doRender(Lnet/minecraft/entity/item/EntityItem;DDDFF)V", "renderItemIntoGUI"}, require = 0,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/item/Item;getIconFromDamageForRenderPass(II)Lnet/minecraft/util/IIcon;"))
    private IIcon customcolors$customLayer(Item item, int damage, int pass, Operation<IIcon> original, @Local ItemStack stack) {
        return CitIcons.icon(stack, original.call(item, damage, pass), pass);
    }
}
