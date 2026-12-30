package dev.replay.mixin.record;

import dev.replay.record.RecordHooks;
import net.minecraft.client.settings.KeyBinding;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyBinding.class)
public abstract class KeyMixin {
  @Inject(method = "onTick", at = @At("HEAD"))
  private static void record$pressed(int keyCode, CallbackInfo ci) {
    RecordHooks.pressed(keyCode);
  }
}
