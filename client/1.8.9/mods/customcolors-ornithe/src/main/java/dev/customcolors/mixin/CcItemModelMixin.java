package dev.customcolors.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.customcolors.cit.CitModels;
import net.minecraft.client.renderer.ItemModelMesher;
import net.minecraft.client.resources.model.IBakedModel;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Applies custom item models wherever the game asks for the model of a stack.
 */
@Mixin(ItemModelMesher.class)
public abstract class CcItemModelMixin {
    @ModifyReturnValue(method = "getItemModel(Lnet/minecraft/item/ItemStack;)Lnet/minecraft/client/resources/model/IBakedModel;",
        at = @At("RETURN"), require = 0)
    private IBakedModel customcolors$customModel(IBakedModel model, ItemStack stack) {
        return CitModels.model(stack, model, null);
    }
}
