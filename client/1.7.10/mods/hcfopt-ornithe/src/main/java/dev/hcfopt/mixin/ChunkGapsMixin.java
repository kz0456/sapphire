package dev.hcfopt.mixin;

import net.minecraft.client.multiplayer.ChunkProviderClient;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.EmptyChunk;
import net.minecraft.world.chunk.IChunkProvider;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Fills in the sky light gaps of a chunk only once its four neighbors have arrived.
 *
 * <p>A chunk relights the gap down to each lower neighbor. On the client every chunk "exists", and one the server has not
 * sent yet is an empty placeholder with a lowest point of 0. A new chunk at the edge would relight whole columns down
 * to the bottom of the world, only for that work to be thrown away when the real neighbor arrives.
 *
 * <p>The chunk keeps its flags and does the work on a later tick. Can be turned off with -Dsapphire.lightwait=false.
 */
@Mixin(Chunk.class)
public abstract class ChunkGapsMixin {
  @Unique private static final boolean HCFOPT$WAIT = !"false".equalsIgnoreCase(System.getProperty("sapphire.lightwait"));

  @Shadow public World worldObj;
  @Shadow @Final public int xPosition;
  @Shadow @Final public int zPosition;

  @Inject(method = "recheckGaps", at = @At("HEAD"), cancellable = true, require = 0)
  private void hcfopt$waitForNeighbours(boolean client, CallbackInfo ci) {
    dev.hcfopt.HcfOptHooks.chunkLightWorked = true;
    if (!HCFOPT$WAIT) return;
    World world = this.worldObj;
    if (world == null || !world.isRemote) return;
    IChunkProvider provider = world.getChunkProvider();
    if (!(provider instanceof ChunkProviderClient)) return;
    int x = this.xPosition, z = this.zPosition;
    if (hcfopt$missing(provider, x + 1, z) || hcfopt$missing(provider, x - 1, z)
        || hcfopt$missing(provider, x, z + 1) || hcfopt$missing(provider, x, z - 1)) {
      ci.cancel();
    }
  }

  /**
   * Invoked for the chunk's first sky light pass, also from the client chunk walk.
   */
  @Inject(method = "m_58040363", at = @At("HEAD"), require = 0)
  private void hcfopt$lightPopulateStarts(CallbackInfo ci) {
    dev.hcfopt.HcfOptHooks.chunkLightWorked = true;
  }

  @Unique
  private static boolean hcfopt$missing(IChunkProvider provider, int x, int z) {
    return provider.provideChunk(x, z) instanceof EmptyChunk;
  }
}
