package dev.hcfopt.mixin;

import dev.hcfopt.FlowMemo;
import net.minecraft.block.Block;
import net.minecraft.world.chunk.Chunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Forgets the remembered liquid flows when a block or metadata changes in a chunk (see {@link FlowMemo}).
 */
@Mixin(Chunk.class)
abstract class FlowMemoChunkMixin {
    @Inject(method = "setBlockIDWithMetadata", at = @At("HEAD"), require = 0)
    private void hcfopt$blockSet(int x, int y, int z, Block block, int meta, CallbackInfoReturnable<Boolean> cir) {
        FlowMemo.blockChanged(((Chunk) (Object) this).worldObj);
    }

    @Inject(method = "setBlockMetadata", at = @At("HEAD"), require = 0)
    private void hcfopt$metadataSet(int x, int y, int z, int meta, CallbackInfoReturnable<Boolean> cir) {
        FlowMemo.blockChanged(((Chunk) (Object) this).worldObj);
    }
}
