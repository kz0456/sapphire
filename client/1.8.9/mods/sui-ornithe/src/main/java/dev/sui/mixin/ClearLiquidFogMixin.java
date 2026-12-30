package dev.sui.mixin;

import dev.sui.feature.viewoverlays.ViewOverlaysModule;
import net.minecraft.block.Block;
import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.client.renderer.EntityRenderer;
import net.minecraft.entity.Entity;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Makes the fog see air while the camera is in a liquid the player cleared, for "Clear water" and "Clear lava".
 *
 * <p>The liquid blocks and their surface are drawn as usual.
 */
@Mixin(EntityRenderer.class)
public abstract class ClearLiquidFogMixin {
  @Redirect(method = {"setupFog", "updateFogColor"}, at = @At(value = "INVOKE",
      target = "Lnet/minecraft/client/renderer/ActiveRenderInfo;getBlockAtEntityViewpoint(Lnet/minecraft/world/World;Lnet/minecraft/entity/Entity;F)Lnet/minecraft/block/Block;"),
      require = 0)
  private Block sui$fogBlock(World world, Entity viewer, float partialTicks) {
    return ViewOverlaysModule.fogBlock(ActiveRenderInfo.getBlockAtEntityViewpoint(world, viewer, partialTicks));
  }
}
