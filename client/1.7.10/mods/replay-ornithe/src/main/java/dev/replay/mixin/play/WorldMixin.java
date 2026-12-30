package dev.replay.mixin.play;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.replay.play.PlayHooks;
import net.minecraft.world.World;
import net.minecraft.world.WorldProvider;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Applies the time of day chosen for a clip.
 */
@Mixin(value = World.class, priority = 2000)
public abstract class WorldMixin {
  @WrapOperation(method = "getCelestialAngle", at = @At(value = "INVOKE",
      target = "Lnet/minecraft/world/WorldProvider;calculateCelestialAngle(JF)F"))
  private float play$timeOfDay(WorldProvider provider, long time, float partialTicks, Operation<Float> original) {
    int wanted = PlayHooks.timeOfDay;
    if (wanted < 0) return original.call(provider, time, partialTicks);
    return original.call(provider, time - Math.floorMod(time, 24000L) + wanted, 0F);
  }
}
