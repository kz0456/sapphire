package dev.hcfopt.mixin;

import net.minecraft.util.Timer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Runs the game clock at full precision.
 *
 * <p>1.7.10 reads it in whole milliseconds, which makes movement between ticks advance in uneven steps at high frame
 * rates. The number and spacing of ticks stay the same.
 */
@Mixin(Timer.class)
public abstract class TimerMixin {
  /**
   * Returns the time in seconds that updateTimer measures from.
   */
  @ModifyVariable(method = "updateTimer", at = @At("STORE"), ordinal = 0, require = 1)
  private double hcfopt$preciseTime(double wholeMillis) {
    return System.nanoTime() / 1.0E9;
  }
}
