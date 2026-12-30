package dev.sui.mixin;

import dev.sui.Sui;
import net.minecraft.client.settings.KeyBinding;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Counts every press of a key or mouse button as the game reads it from its input queue.
 *
 * <p>The CPS module needs this, as the game discards left clicks made while an item is in use.
 */
@Mixin(KeyBinding.class)
public abstract class KeyPressMixin {
  @Inject(method = "onTick", at = @At("HEAD"), require = 0)
  private static void sui$keyPress(int keyCode, CallbackInfo ci) {
    Sui.keyPress(keyCode);
  }
}
