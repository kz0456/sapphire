package dev.sui.mixin;

import dev.sui.hud.module.ToggleSprintModule;
import net.minecraft.util.MovementInput;
import net.minecraft.util.MovementInputFromOptions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Keeps the player sneaking with the toggle of Toggle sprint after vanilla has read the keys.
 */
@Mixin(MovementInputFromOptions.class)
public abstract class MovementInputMixin extends MovementInput {
  @Inject(method = "updatePlayerMoveState", at = @At("RETURN"), require = 0)
  private void sui$toggleSneak(CallbackInfo ci) {
    try {
      // the held key is left to vanilla, and the toggle only adds to it
      if (this.sneak || !ToggleSprintModule.sneakHeld()) return;
      this.sneak = true;
      // vanilla slows movement to 30 percent in updatePlayerMoveState if sneak is set, so this has to be repeated for
      // the changed state
      this.moveStrafe *= 0.3F;
      this.moveForward *= 0.3F;
    } catch (Throwable ignored) {
      // vanilla's sneak stays as it was if this fails
    }
  }
}
