package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.sui.Sui;
import dev.sui.feature.skyclock.SkyClockModule;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Shows the moon phase chosen in Time Changer in the client's world.
 */
@Mixin(World.class)
public abstract class SkyClockWorldMixin {
  @ModifyReturnValue(method = "getMoonPhase", at = @At("RETURN"), require = 0)
  private int sui$shownMoon(int phase) {
    try {
      SkyClockModule module = SkyClockModule.active();
      return module == null ? phase : module.moonPhase(this, phase);
    } catch (Throwable error) {
      Sui.reportOnce("Time Changer moon phase", error);
      return phase;
    }
  }
}
