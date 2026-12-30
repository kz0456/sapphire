package dev.sui.mixin;

import dev.sui.feature.hurttint.HurtTintModule;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.network.play.server.S0BPacketAnimation;
import net.minecraft.network.play.server.S19PacketEntityStatus;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Reports hurts and the sparkles of critical hits to Damage Tint.
 *
 * <p>This runs on the client thread once the game has applied them.
 */
@Mixin(NetHandlerPlayClient.class)
public abstract class HurtTintNetHandlerMixin {
  @Inject(method = "handleEntityStatus", at = @At("TAIL"), require = 0)
  private void sui$hurtTintStatus(S19PacketEntityStatus packet, CallbackInfo ci) {
    HurtTintModule.statusHandled(packet);
  }

  @Inject(method = "handleAnimation", at = @At("TAIL"), require = 0)
  private void sui$hurtTintAnimation(S0BPacketAnimation packet, CallbackInfo ci) {
    HurtTintModule.animationHandled(packet);
  }
}
