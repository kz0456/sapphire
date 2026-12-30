package dev.replay.mixin.record;

import dev.replay.record.RecordHooks;
import net.minecraft.client.entity.EntityPlayerSP;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityPlayerSP.class)
public abstract class CloseMixin {
  @Inject(method = "closeScreen", at = @At("HEAD"))
  private void record$closed(CallbackInfo ci) {
    RecordHooks.closed(((EntityPlayerSP) (Object) this).openContainer.windowId);
  }
}
