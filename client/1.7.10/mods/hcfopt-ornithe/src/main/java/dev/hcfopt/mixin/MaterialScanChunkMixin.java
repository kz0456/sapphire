package dev.hcfopt.mixin;

import dev.hcfopt.MaterialScans;
import net.minecraft.block.Block;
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
    @Inject(method = "setBlockIDWithMetadata", at = @At("HEAD"), require = 0)
    private void hcfopt$scanBlockSet(int x, int y, int z, Block block, int meta, CallbackInfoReturnable<Boolean> cir) {
        MaterialScans.blockChanged(((Chunk) (Object) this).worldObj);
    }

    @Inject(method = "setBlockMetadata", at = @At("HEAD"), require = 0)
    private void hcfopt$scanMetadataSet(int x, int y, int z, int meta, CallbackInfoReturnable<Boolean> cir) {
        MaterialScans.blockChanged(((Chunk) (Object) this).worldObj);
    }

    @Inject(method = "fillChunk", at = @At("HEAD"), require = 0)
    private void hcfopt$scanChunkFilled(byte[] data, int sections, int extended, boolean full, CallbackInfo ci) {
        MaterialScans.chunksChanged();
    }

    @Inject(method = "setStorageArrays", at = @At("HEAD"), require = 0)
    private void hcfopt$scanStorageSet(ExtendedBlockStorage[] arrays, CallbackInfo ci) {
        MaterialScans.chunksChanged();
    }
}
