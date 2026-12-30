package dev.sui.mixin;

import dev.sui.feature.rawinput.RawInputModule;
import dev.sui.input.CursorTrail;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "pl.tomgirl.pylon.window.MouseSdl", remap = false)
public abstract class PylonMouseMixin {
  @Shadow private boolean grabbed;

  /**
   * Records a movement of the cursor.
   *
   * <p>This is not done in the game's event queue, as Pylon merges the movements of a tick there.
   */
  @Inject(method = "putMouseMotionEvent", at = @At("HEAD"), require = 1)
  private void sui$cursorMoved(double x, double y, long nanos, CallbackInfo ci) {
    if (!grabbed) CursorTrail.add(nanos, (int) x, (int) y);
  }

  // Pylon already scales the free cursor, so the two constants only apply to grabbed movement
  @ModifyConstant(method = "processMouseEvent", constant = @Constant(doubleValue = 1.0, ordinal = 0), require = 1)
  private double sui$relativeScaleX(double vanilla) {
    return RawInputModule.scaleX();
  }

  @ModifyConstant(method = "processMouseEvent", constant = @Constant(doubleValue = 1.0, ordinal = 1), require = 1)
  private double sui$relativeScaleY(double vanilla) {
    return RawInputModule.scaleY();
  }
}
