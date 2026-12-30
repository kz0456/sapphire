package dev.sui.mixin;

import dev.sui.config.GlobalOptions;
import dev.sui.terrain.TerrainPreload;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ChunkProviderClient;
import net.minecraft.util.MathHelper;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = ChunkProviderClient.class, priority = 900)
abstract class TerrainPreloadProviderMixin implements TerrainPreload.Provider {
  @Shadow private World worldObj;
  @Shadow public abstract Chunk provideChunk(int x, int z);
  @Unique private Map<Long, Chunk> sui$preloaded;
  @Unique private int sui$centerX, sui$centerZ, sui$radius;

  @Override
  public Chunk sui$cachedChunk(long key) {
    return sui$preloaded == null ? null : sui$preloaded.get(key);
  }

  @Override
  public void sui$clearCachedChunks() {
    sui$preloaded = null;
    sui$radius = 0;
  }

  @Inject(method = "unloadChunk", at = @At("HEAD"))
  private void sui$saveTerrain(int x, int z, CallbackInfo ci) {
    if (GlobalOptions.preloadedChunks == 0) return;
    Minecraft mc = Minecraft.getMinecraft();
    if (worldObj != mc.theWorld || mc.isIntegratedServerRunning() || mc.thePlayer == null) return;
    sui$updateCache(mc);
    if (!sui$inRange(x, z)) return;
    Chunk chunk = provideChunk(x, z);
    if (chunk.isEmpty() || !chunk.isTerrainPopulated()) return;
    if (sui$preloaded == null) sui$preloaded = new HashMap<>();
    sui$preloaded.put(TerrainPreload.key(x, z), TerrainPreload.copy(worldObj, chunk));
  }

  @Inject(method = "loadChunk", at = @At("HEAD"))
  private void sui$preferNewTerrain(int x, int z, CallbackInfoReturnable<Chunk> ci) {
    if (sui$preloaded != null) sui$preloaded.remove(TerrainPreload.key(x, z));
  }

  @Inject(method = "unloadQueuedChunks", at = @At("HEAD"))
  private void sui$trimCache(CallbackInfoReturnable<Boolean> ci) {
    if (sui$preloaded == null || sui$preloaded.isEmpty()) return;
    Minecraft mc = Minecraft.getMinecraft();
    if (worldObj == mc.theWorld && mc.thePlayer != null) sui$updateCache(mc);
  }

  @Unique
  private boolean sui$inRange(int x, int z) {
    return sui$radius > 0 && Math.abs(x - sui$centerX) <= sui$radius && Math.abs(z - sui$centerZ) <= sui$radius;
  }

  @Unique
  private void sui$updateCache(Minecraft mc) {
    int x = MathHelper.floor_double(mc.thePlayer.posX) >> 4;
    int z = MathHelper.floor_double(mc.thePlayer.posZ) >> 4;
    int radius = GlobalOptions.preloadedChunks;
    if (x == sui$centerX && z == sui$centerZ && radius == sui$radius) return;
    sui$centerX = x;
    sui$centerZ = z;
    sui$radius = radius;
    if (sui$preloaded == null) return;
    Iterator<Chunk> chunks = sui$preloaded.values().iterator();
    while (chunks.hasNext()) {
      Chunk chunk = chunks.next();
      if (sui$inRange(chunk.xPosition, chunk.zPosition)) continue;
      chunks.remove();
      int blockX = chunk.xPosition << 4, blockZ = chunk.zPosition << 4;
      worldObj.markBlockRangeForRenderUpdate(blockX, 0, blockZ, blockX + 15, 255, blockZ + 15);
    }
  }
}
