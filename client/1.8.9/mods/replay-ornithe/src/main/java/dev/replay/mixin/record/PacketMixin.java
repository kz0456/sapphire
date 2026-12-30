package dev.replay.mixin.record;

import dev.replay.record.RecordHooks;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.network.INetHandler;
import net.minecraft.network.Packet;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Records a packet where it is applied on the client thread.
 */
@Mixin(targets = "net.minecraft.network.PacketThreadUtil$1")
public abstract class PacketMixin {
  @Shadow @Final Packet<?> f_54564080;
  @Shadow @Final INetHandler f_26049944;

  @Inject(method = "run", at = @At("HEAD"))
  private void record$applying(CallbackInfo ci) {
    if (this.f_26049944 instanceof NetHandlerPlayClient) RecordHooks.applying(this.f_54564080);
  }

  @Inject(method = "run", at = @At("RETURN"))
  private void record$applied(CallbackInfo ci) {
    if (this.f_26049944 instanceof NetHandlerPlayClient) RecordHooks.applied();
  }
}
