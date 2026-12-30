package dev.hcfopt.mixin;

import dev.sapphire.replay.ReplayState;
import net.minecraft.client.multiplayer.ChunkProviderClient;
import net.minecraft.util.LongHashMap;
import net.minecraft.world.chunk.Chunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Limits the sky light work of a tick and speeds up chunk lookups.
 *
 * <p>The game stops that work after 5 ms, but reads a clock that on Windows may only move every 15.6 ms. A precise clock
 * makes the limit real, and 2 ms keeps the frame short. Chunks that did not get their turn do it on a later tick.
 *
 * <p>Most block and light reads ask for a chunk handed out shortly before, so recent chunks are remembered by position.
 */
@Mixin(ChunkProviderClient.class)
public abstract class ChunkProviderClientMixin {
  @Unique private long hcfopt$clockMs;
  @Unique private int hcfopt$clockReads;

  /**
   * Starts the chunk walk with a fresh clock reading.
   */
  @Inject(method = "unloadQueuedChunks", at = @At("HEAD"), require = 0)
  private void hcfopt$clockStart(CallbackInfoReturnable<Boolean> cir) {
    hcfopt$clockReads = 0;
  }

  /**
   * Reads the clock only at the start, after a chunk that did light work and every 16th chunk.
   *
   * <p>The game reads it once per loaded chunk, though nearly every chunk has nothing to do.
   */
  @Redirect(method = "unloadQueuedChunks",
      at = @At(value = "INVOKE", target = "Ljava/lang/System;currentTimeMillis()J"), require = 0)
  private long hcfopt$fineClock() {
    // time stands still, so that all light work is done
    if (ReplayState.active) return hcfopt$clockMs;
    if ((hcfopt$clockReads++ & 15) == 0 || dev.hcfopt.HcfOptHooks.chunkLightWorked) {
      dev.hcfopt.HcfOptHooks.chunkLightWorked = false;
      hcfopt$clockMs = System.nanoTime() / 1000000L;
    }
    return hcfopt$clockMs;
  }

  @ModifyConstant(method = "unloadQueuedChunks", constant = @Constant(longValue = 5L), require = 0)
  private long hcfopt$lightBudget(long ms) {
    return 2L;
  }

  /**
   * The chunks handed out recently, one slot per position in a window of 8 x 8 chunks.
   *
   * <p>The chunks around a mob or a player never push each other out. A slot only answers for the position it holds, and
   * all are emptied whenever a chunk is loaded or unloaded.
   */
  @Unique private final Chunk[] hcfopt$recent = new Chunk[64];

  @Redirect(method = "provideChunk",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/util/LongHashMap;getValueByKey(J)Ljava/lang/Object;"), require = 0)
  private Object hcfopt$lastChunk(LongHashMap map, long key) {
    // loads, unloads and the slot clearing happen on the game thread, so other threads read the map
    if (Thread.currentThread() != dev.hcfopt.HcfOptHooks.clientThread) return map.getValueByKey(key);
    int x = (int) key, z = (int) (key >>> 32);
    int slot = (x & 7) << 3 | (z & 7);
    Chunk[] recent = hcfopt$recent;
    Chunk known = recent[slot];
    if (known != null && known.xPosition == x && known.zPosition == z) return known;
    Object found = map.getValueByKey(key);
    if (found != null) recent[slot] = (Chunk) found;
    return found;
  }

  @Inject(method = "unloadChunk", at = @At("RETURN"), require = 0)
  private void hcfopt$forgetUnloaded(int x, int z, CallbackInfo ci) {
    java.util.Arrays.fill(hcfopt$recent, null);
  }

  @Inject(method = "loadChunk", at = @At("RETURN"), require = 0)
  private void hcfopt$forgetReplaced(int x, int z, CallbackInfoReturnable<Chunk> cir) {
    java.util.Arrays.fill(hcfopt$recent, null);
  }
}
