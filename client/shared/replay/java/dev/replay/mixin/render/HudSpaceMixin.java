package dev.replay.mixin.render;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.replay.render.Scene;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Scales Sapphire's HUD with the picture.
 *
 * <p>The HUD counts in pixels, so its boxes have to grow in a picture larger than the recorded window.
 */
@Pseudo
@Mixin(targets = "dev.sui.hud.HudSpace", remap = false)
public abstract class HudSpaceMixin {
  @Unique private int replay$pixels;

  @ModifyExpressionValue(method = "<init>", at = @At(value = "CONSTANT", args = "floatValue=2.0", ordinal = 0),
      require = 0)
  private float replay$unit(float pixels, int displayWidth, int displayHeight, int guiScale, int mode) {
    int wanted = Scene.hudPixels(mode == 0);
    // the constructor doubles it above GUI scale 4
    return wanted == 0 ? pixels : mode == 0 && guiScale > 4 ? wanted / 2F : wanted;
  }

  @Inject(method = "<init>", at = @At("RETURN"), require = 0)
  private void replay$made(int displayWidth, int displayHeight, int guiScale, int mode, CallbackInfo callback) {
    replay$pixels = Scene.hudPixels(mode == 0);
  }

  @Inject(method = "same", at = @At("HEAD"), cancellable = true, require = 0)
  private void replay$same(int displayWidth, int displayHeight, int guiScale, int mode,
      CallbackInfoReturnable<Boolean> callback) {
    if (replay$pixels != Scene.hudPixels(mode == 0)) callback.setReturnValue(false);
  }
}
