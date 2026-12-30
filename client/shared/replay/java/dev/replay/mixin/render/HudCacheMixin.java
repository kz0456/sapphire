package dev.replay.mixin.render;

import dev.replay.render.Scene;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Draws the boxes of Sapphire's HUD directly in a replay picture.
 *
 * <p>The cached picture of the HUD belongs to the window and to real time.
 */
@Pseudo
@Mixin(targets = "dev.sui.hud.HudCache", remap = false)
public abstract class HudCacheMixin {
  @Inject(method = "active", at = @At("HEAD"), cancellable = true, require = 0)
  private static void replay$active(CallbackInfoReturnable<Boolean> callback) {
    if (Scene.view != null) callback.setReturnValue(false);
  }
}
