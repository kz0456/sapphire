package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import dev.sui.hud.module.ToggleSprintModule;
import net.minecraft.client.entity.EntityPlayerSP;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Slice;

@Mixin(EntityPlayerSP.class)
public abstract class ToggleSprintPlayerMixin {
  @ModifyExpressionValue(method = "onLivingUpdate", at = @At(value = "INVOKE",
      target = "Lnet/minecraft/client/settings/KeyBinding;getIsKeyPressed()Z"), require = 2)
  private boolean sui$sprintKeyDown(boolean physicallyDown) {
    // keep the toggle available after item use while keeping vanilla's sprint checks
    return physicallyDown || ToggleSprintModule.sprintHeld();
  }

  @WrapWithCondition(method = "onLivingUpdate", at = @At(value = "INVOKE",
      target = "Lnet/minecraft/client/entity/EntityPlayerSP;setSprinting(Z)V"),
      slice = @Slice(
          from = @At(value = "INVOKE", target = "Lnet/minecraft/client/settings/KeyBinding;getIsKeyPressed()Z", ordinal = 0),
          to = @At(value = "INVOKE", target = "Lnet/minecraft/client/settings/KeyBinding;getIsKeyPressed()Z", ordinal = 1)),
      require = 1)
  private boolean sui$allowDoubleTapStart(EntityPlayerSP player, boolean sprinting) {
    return !sprinting || ToggleSprintModule.allowsDoubleTap();
  }
}
