package dev.sui.mixin;

import dev.sui.config.GlobalOptions;
import net.minecraft.block.Block;
import net.minecraft.client.renderer.RenderBlocks;
import net.minecraft.init.Blocks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Hides glass in the world, including its frame, for the clear glass setting.
 *
 * <p>Both renderers mesh blocks through this, the Vulkan one also on its worker threads. Glass items in the hand and the
 * inventory are not affected.
 */
@Mixin(RenderBlocks.class)
public abstract class ClearGlassRenderBlocksMixin {
  @Inject(method = "renderBlockByRenderType", at = @At("HEAD"), cancellable = true, require = 0)
  private void sui$clearGlass(Block block, int x, int y, int z, CallbackInfoReturnable<Boolean> cir) {
    int mode = GlobalOptions.clearGlass;
    if (mode == 0) return;
    if (block == Blocks.glass || block == Blocks.glass_pane
        || (mode > 1 && (block == Blocks.stained_glass || block == Blocks.stained_glass_pane))) cir.setReturnValue(false);
  }
}
