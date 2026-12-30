package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.sui.feature.Features;
import dev.sui.feature.skyclock.SkyClockModule;
import net.minecraft.client.multiplayer.WorldClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Makes the world advance its clock from the stored time while Time Changer is on.
 *
 * <p>The world reads the time and writes it back plus one, so the shown time would otherwise be stored.
 */
@Mixin(WorldClient.class)
public abstract class SkyClockWorldClientMixin {
  @WrapOperation(method = "tick", at = @At(value = "INVOKE",
      target = "Lnet/minecraft/client/multiplayer/WorldClient;getWorldTime()J"), require = 0)
  private long sui$storedTimeForClockStep(WorldClient world, Operation<Long> original) {
    SkyClockModule module = Features.get(SkyClockModule.class);
    if (module == null) return original.call(world);
    module.rawBegin();
    try {
      return original.call(world);
    } finally {
      module.rawEnd();
    }
  }
}
