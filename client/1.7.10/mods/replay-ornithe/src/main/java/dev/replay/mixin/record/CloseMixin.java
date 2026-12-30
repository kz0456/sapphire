package dev.replay.mixin.record;

import dev.replay.record.RecordHooks;
import net.minecraft.client.entity.EntityClientPlayerMP;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityClientPlayerMP.class)
public abstract class CloseMixin {
  @Inject(method = "closeScreen", at = @At("HEAD"))
  private void record$closed(CallbackInfo ci) {
    RecordHooks.closed(((EntityClientPlayerMP) (Object) this).openContainer.windowId);
  }
}
