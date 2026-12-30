package dev.sui.mixin;

import dev.sui.Sui;
import dev.sui.feature.lookaround.LookAroundModule;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Makes mouse movement turn the camera instead of the player during Freelook.
 */
@Mixin(Entity.class)
public abstract class LookAroundEntityMixin {
  @Inject(method = "setAngles", at = @At("HEAD"), cancellable = true, require = 0)
  private void sui$lookAroundTurn(float yawDelta, float pitchDelta, CallbackInfo ci) {
    LookAroundModule look = LookAroundModule.instance();
    if (look == null) return;
    try {
      if (look.turn((Entity) (Object) this, yawDelta, pitchDelta)) ci.cancel();
    } catch (Throwable error) {
      Sui.reportOnce("freelook turn", error);
    }
  }
}
