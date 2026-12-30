package dev.customcolors.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.customcolors.cit.CitModels;
import net.minecraft.client.renderer.entity.RenderItem;
import net.minecraft.client.resources.model.IBakedModel;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Applies the custom models of a drawn bow and a cast rod, which the game picks after the item's own model.
 */
@Mixin(RenderItem.class)
public abstract class CcItemStateMixin {
    @WrapOperation(method = "renderItemModelForEntity", require = 0, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/resources/model/ModelManager;getModel(Lnet/minecraft/client/resources/model/ModelResourceLocation;)Lnet/minecraft/client/resources/model/IBakedModel;"))
    private IBakedModel customcolors$customState(ModelManager models, ModelResourceLocation name, Operation<IBakedModel> original,
            @Local(argsOnly = true) ItemStack stack) {
        return CitModels.model(stack, original.call(models, name), name.getResourcePath());
    }
}
