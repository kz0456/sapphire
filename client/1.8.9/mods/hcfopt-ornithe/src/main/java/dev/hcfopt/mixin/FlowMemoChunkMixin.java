package dev.hcfopt.mixin;

import dev.hcfopt.FlowMemo;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.BlockPos;
import net.minecraft.world.chunk.Chunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Forgets the remembered liquid flows when a block changes in a chunk (see {@link FlowMemo}).
 */
@Mixin(Chunk.class)
abstract class FlowMemoChunkMixin {
    @Inject(method = "setBlockState", at = @At("HEAD"), require = 0)
    private void hcfopt$blockSet(BlockPos pos, IBlockState state, CallbackInfoReturnable<IBlockState> cir) {
        FlowMemo.blockChanged(((Chunk) (Object) this).getWorld());
    }
}
