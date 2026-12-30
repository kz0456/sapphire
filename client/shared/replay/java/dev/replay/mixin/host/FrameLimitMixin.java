package dev.replay.mixin.host;

import dev.replay.play.PlayHooks;
import dev.sapphire.replay.ReplayState;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Removes the frame limit while a video is made or a replay jumps to another place.
 *
 * <p>The high priority applies this after Sapphire's own limits, including the one for a window in the background.
 */
@Mixin(value = Minecraft.class, priority = 3000)
public abstract class FrameLimitMixin {
  /**
   * A limit the game never waits for, which is the case from 260 on.
   */
  private static final int UNLIMITED = 10_000;

  @Inject(method = "getLimitFramerate", at = @At("RETURN"), cancellable = true)
  private void replay$noLimit(CallbackInfoReturnable<Integer> cir) {
    if (ReplayState.exporting || PlayHooks.hurry) cir.setReturnValue(UNLIMITED);
  }
}
