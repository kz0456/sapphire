package dev.hcfopt.mixin;

import dev.hcfopt.MaterialScans;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.BlockPos;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Forgets the remembered box scans whenever a chunk's blocks change (see {@link MaterialScans}).
 */
@Mixin(Chunk.class)
abstract class MaterialScanChunkMixin {
    @Inject(method = "setBlockState", at = @At("HEAD"), require = 0)
    private void hcfopt$scanBlockSet(BlockPos pos, IBlockState state, CallbackInfoReturnable<IBlockState> cir) {
        MaterialScans.blockChanged(((Chunk) (Object) this).getWorld());
    }

    @Inject(method = "fillChunk", at = @At("HEAD"), require = 0)
    private void hcfopt$scanChunkFilled(byte[] data, int sections, boolean full, CallbackInfo ci) {
        MaterialScans.chunksChanged();
    }

    @Inject(method = "setStorageArrays", at = @At("HEAD"), require = 0)
    private void hcfopt$scanStorageSet(ExtendedBlockStorage[] arrays, CallbackInfo ci) {
        MaterialScans.chunksChanged();
    }
}
