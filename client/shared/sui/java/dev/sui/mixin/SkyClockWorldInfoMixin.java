package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.sui.Sui;
import dev.sui.feature.skyclock.SkyClockModule;
import net.minecraft.world.storage.WorldInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Shows the time of day chosen in Time Changer in the client's world.
 */
@Mixin(WorldInfo.class)
public abstract class SkyClockWorldInfoMixin {
  @ModifyReturnValue(method = "getWorldTime", at = @At("RETURN"), require = 0)
  private long sui$shownTime(long stored) {
    try {
      SkyClockModule module = SkyClockModule.active();
      return module == null ? stored : module.worldTime(this, stored);
    } catch (Throwable error) {
      Sui.reportOnce("Time Changer world time", error);
      return stored;
    }
  }
}
