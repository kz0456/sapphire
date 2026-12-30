package dev.sui.mixin;

import dev.sui.feature.hideblocks.HideBlocksModule;
import net.minecraft.block.Block;
import net.minecraft.client.renderer.RenderBlocks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Hides foliage in the world.
 *
 * <p>Most of it overrides getRenderType in 1.7.10, so the render type set on Block does not reach it. Every block in the
 * world is meshed through this method, by the Vulkan renderer also on its worker threads. Items in the hand and the
 * inventory are not.
 */
@Mixin(RenderBlocks.class)
public abstract class HideBlocksRenderBlocksMixin {
  @Inject(method = "renderBlockByRenderType", at = @At("HEAD"), cancellable = true, require = 0)
  private void sui$hide(Block block, int x, int y, int z, CallbackInfoReturnable<Boolean> cir) {
    if (HideBlocksModule.hides(block)) cir.setReturnValue(false);
  }
}
