package dev.sui.mixin;

import net.minecraft.client.settings.GameSettings;
import net.minecraft.util.MovementInput;
import net.minecraft.util.MovementInputFromOptions;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Makes a jump key that was pressed and released between two ticks still jump.
 *
 * <p>The game only checks whether it is down at the tick.
 */
@Mixin(MovementInputFromOptions.class)
public abstract class JumpTapMixin extends MovementInput {
  @Shadow @Final private GameSettings gameSettings;

  @Inject(method = "updatePlayerMoveState", at = @At("RETURN"), require = 1)
  private void sui$jumpTap(CallbackInfo ci) {
    // presses are counted as they are read, and nothing else in the game takes those of this key
    while (gameSettings.keyBindJump.isPressed()) jump = true;
  }
}
