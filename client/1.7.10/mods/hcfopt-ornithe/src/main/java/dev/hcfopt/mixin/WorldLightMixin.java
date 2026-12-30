package dev.hcfopt.mixin;

import dev.hcfopt.LightQueue;
import dev.hcfopt.LocalLight;
import net.minecraft.world.EnumSkyBlock;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Sends client light updates through the {@link LightQueue}.
 */
@Mixin(World.class)
public abstract class WorldLightMixin {
  @Shadow private int computeLightValue(int x, int y, int z, EnumSkyBlock type) { throw new AssertionError(); }

  @Redirect(method = "updateLightByType", at = @At(value = "INVOKE",
      target = "Lnet/minecraft/world/World;computeLightValue(IIILnet/minecraft/world/EnumSkyBlock;)I"), require = 0)
  private int hcfopt$localLight(World world, int x, int y, int z, EnumSkyBlock type) {
    if (world.isRemote && LightQueue.enabled) {
      int value = LocalLight.compute(world, x, y, z, type);
      if (value >= 0) return value;
    }
    return computeLightValue(x, y, z, type);
  }

  @Inject(method = "updateLightByType", at = @At("HEAD"), cancellable = true, require = 0)
  private void hcfopt$queueLight(EnumSkyBlock type, int x, int y, int z, CallbackInfoReturnable<Boolean> cir) {
    if (LightQueue.defer((World) (Object) this, type, x, y, z)) cir.setReturnValue(Boolean.TRUE);
  }
}
