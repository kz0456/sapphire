package dev.hcfopt.mixin;

import net.minecraft.util.LongHashMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Spreads the loaded chunks over the whole map.
 *
 * <p>The game folds a chunk's key down to x ^ z before hashing it, so with a few hundred chunks most share a handful of
 * buckets and every lookup walks a long chain.
 */
@Mixin(LongHashMap.class)
public abstract class LongHashMapMixin {
  @Redirect(
      method = "getHashedKey",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/util/LongHashMap;hash(I)I"),
      require = 0)
  private static int hcfopt$spread(int folded, long key) {
    key ^= key >>> 33;
    key *= 0xff51afd7ed558ccdL;
    key ^= key >>> 33;
    key *= 0xc4ceb9fe1a85ec53L;
    key ^= key >>> 33;
    return (int) key;
  }
}
