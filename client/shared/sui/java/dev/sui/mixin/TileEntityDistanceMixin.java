package dev.sui.mixin;

import dev.sui.config.GlobalOptions;
import net.minecraft.client.renderer.tileentity.TileEntityRendererDispatcher;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Hides block entities such as chests, portals and spawners beyond the "Block entity distance".
 */
@Mixin(TileEntityRendererDispatcher.class)
public abstract class TileEntityDistanceMixin {
  @ModifyExpressionValue(method = "renderTileEntity", at = @At(value = "INVOKE",
      target = "Lnet/minecraft/tileentity/TileEntity;getMaxRenderDistanceSquared()D"))
  private double sui$limit(double vanillaDistanceSquared) {
    int blocks = GlobalOptions.tileDistance;
    return dev.sui.render.EntityRange.limited(blocks)
        ? Math.min(vanillaDistanceSquared, (double) blocks * blocks) : vanillaDistanceSquared;
  }
}
