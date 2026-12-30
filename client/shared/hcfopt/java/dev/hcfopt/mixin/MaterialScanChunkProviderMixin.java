package dev.hcfopt.mixin;

import dev.hcfopt.MaterialScans;
import net.minecraft.client.multiplayer.ChunkProviderClient;
import net.minecraft.world.chunk.Chunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Tells {@link MaterialScans} when a client chunk appears or goes away.
 */
@Mixin(ChunkProviderClient.class)
abstract class MaterialScanChunkProviderMixin {
    @Inject(method = "loadChunk", at = @At("HEAD"), require = 0)
    private void hcfopt$scanChunkLoad(int x, int z, CallbackInfoReturnable<Chunk> cir) {
        MaterialScans.chunksChanged();
    }

    @Inject(method = "unloadChunk", at = @At("HEAD"), require = 0)
    private void hcfopt$scanChunkUnload(int x, int z, CallbackInfo ci) {
        MaterialScans.chunksChanged();
    }
}
