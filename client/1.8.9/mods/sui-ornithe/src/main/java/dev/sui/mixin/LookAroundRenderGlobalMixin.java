package dev.sui.mixin;

import dev.sui.feature.lookaround.LookAroundModule;
import net.minecraft.client.renderer.RenderGlobal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Works out chunk visibility for where the camera looks instead of where the player faces.
 *
 * <p>The player carries the camera angles for the length of these methods, and the module counts nested calls.
 */
@Mixin(RenderGlobal.class)
public abstract class LookAroundRenderGlobalMixin {
  @Inject(method = "setupTerrain", at = @At("HEAD"), require = 0)
  private void sui$lookAroundLendTerrain(CallbackInfo ci) {
    LookAroundModule look = LookAroundModule.instance();
    if (look != null) look.lendAngles();
  }

  @Inject(method = "setupTerrain", at = @At("RETURN"), require = 0)
  private void sui$lookAroundGiveBackTerrain(CallbackInfo ci) {
    LookAroundModule look = LookAroundModule.instance();
    if (look != null) look.returnAngles();
  }

  @Inject(method = "getViewVector", at = @At("HEAD"), require = 0)
  private void sui$lookAroundLendView(CallbackInfoReturnable<?> cir) {
    LookAroundModule look = LookAroundModule.instance();
    if (look != null) look.lendAngles();
  }

  @Inject(method = "getViewVector", at = @At("RETURN"), require = 0)
  private void sui$lookAroundGiveBackView(CallbackInfoReturnable<?> cir) {
    LookAroundModule look = LookAroundModule.instance();
    if (look != null) look.returnAngles();
  }
}
