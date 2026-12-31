package dev.fullbright.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.fullbright.DynamicLights;
import net.minecraft.client.renderer.tileentity.TileEntityRendererDispatcher;
import net.minecraft.tileentity.TileEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Lights chests, signs and other block entities near a moving light.
 */
@Mixin(TileEntityRendererDispatcher.class)
public abstract class TileEntityRendererDispatcherMixin {
    @ModifyExpressionValue(method = "renderTileEntity", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/World;getLightBrightnessForSkyBlocks(IIII)I"), require = 0)
    private int fullbright$light(int light, @Local(argsOnly = true) TileEntity tile) {
        return DynamicLights.brighten(light, tile.xCoord + 0.5, tile.yCoord + 0.5, tile.zCoord + 0.5);
    }
}
