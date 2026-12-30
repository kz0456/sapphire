package dev.replay.mixin.render;

import dev.replay.render.Scene;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "dev.sui.hud.HudManager", remap = false)
public abstract class HudManagerMixin {
  @Inject(method = "paintModule", at = @At("HEAD"), cancellable = true, require = 0)
  private void replay$module(@Coerce Object module, @Coerce Object size, float partialTicks, boolean editor,
      boolean cached, CallbackInfo callback) {
    if (!editor && Scene.hidesModule(module)) callback.cancel();
  }
}
