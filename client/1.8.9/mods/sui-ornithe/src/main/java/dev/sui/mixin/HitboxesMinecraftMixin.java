package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.sui.feature.hitboxes.HitboxesModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.RenderManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Flips the module's toggle instead of the game's debug boxes when F3+B is pressed.
 */
@Mixin(Minecraft.class)
public abstract class HitboxesMinecraftMixin {
  @WrapOperation(method = "runTick",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/RenderManager;setDebugBoundingBox(Z)V"),
      require = 0)
  private void sui$hitboxDebugKey(RenderManager manager, boolean show, Operation<Void> original) {
    if (HitboxesModule.takeDebugKey()) return;
    original.call(manager, show);
  }
}
