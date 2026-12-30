package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.sui.Sui;
import dev.sui.feature.worldfx.WorldEffectsModule;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.entity.RenderLightningBolt;
import net.minecraft.entity.effect.EntityLightningBolt;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hides or recolors lightning bolts.
 *
 * <p>The sky flash and thunder are not changed.
 */
@Mixin(RenderLightningBolt.class)
public abstract class WorldFxLightningMixin {
  @Inject(method = "doRender(Lnet/minecraft/entity/effect/EntityLightningBolt;DDDFF)V", at = @At("HEAD"),
      cancellable = true, require = 0)
  private void sui$boltShown(EntityLightningBolt bolt, double x, double y, double z, float yaw, float partialTicks,
      CallbackInfo ci) {
    try {
      WorldEffectsModule module = WorldEffectsModule.active();
      if (module != null && module.skipBolt()) ci.cancel();
    } catch (Throwable error) {
      Sui.reportOnce("Render Tweaks lightning", error);
    }
  }

  @WrapOperation(method = "doRender(Lnet/minecraft/entity/effect/EntityLightningBolt;DDDFF)V",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/WorldRenderer;color(FFFF)Lnet/minecraft/client/renderer/WorldRenderer;"),
      require = 0)
  private WorldRenderer sui$boltColour(WorldRenderer buffer, float red, float green, float blue, float alpha,
      Operation<WorldRenderer> original) {
    float r = red, g = green, b = blue, a = alpha;
    try {
      WorldEffectsModule module = WorldEffectsModule.active();
      if (module != null && !module.boltIsVanilla()) {
        r = module.boltChannel(0);
        g = module.boltChannel(1);
        b = module.boltChannel(2);
        a = module.boltChannel(3);
      }
    } catch (Throwable error) {
      Sui.reportOnce("Render Tweaks lightning", error);
      r = red; g = green; b = blue; a = alpha;
    }
    return original.call(buffer, r, g, b, a);
  }
}
