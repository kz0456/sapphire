package dev.sui.mixin;

import dev.sui.terrain.TerrainPreload;
import net.minecraft.client.renderer.RegionRenderCache;
import net.minecraft.world.ChunkCache;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(ChunkCache.class)
abstract class TerrainPreloadRegionMixin {
  @Redirect(method = "<init>", at = @At(value = "INVOKE",
      target = "Lnet/minecraft/world/World;getChunkFromChunkCoords(II)Lnet/minecraft/world/chunk/Chunk;"))
  private Chunk sui$terrainForRegion(World world, int x, int z) {
    return (Object) this instanceof RegionRenderCache
        ? TerrainPreload.chunkForRender(world, x, z) : world.getChunkFromChunkCoords(x, z);
  }
}
