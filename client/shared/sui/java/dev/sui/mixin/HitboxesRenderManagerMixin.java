package dev.sui.mixin;

import dev.sui.feature.hitboxes.HitboxesModule;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hides the game's own debug boxes while Hitboxes draws its own.
 */
@Mixin(RenderManager.class)
public abstract class HitboxesRenderManagerMixin {
  @Inject(method = "renderDebugBoundingBox", at = @At("HEAD"), cancellable = true, require = 0)
  private void sui$hideGameBoxes(Entity entity, double x, double y, double z, float yaw, float partialTicks,
      CallbackInfo ci) {
    if (HitboxesModule.hidesGameBoxes()) ci.cancel();
  }
}
