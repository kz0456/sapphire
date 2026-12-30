package dev.sui.mixin;

import dev.sui.feature.duelinfo.DuelPackets;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.network.play.server.S0BPacketAnimation;
import net.minecraft.network.play.server.S19PacketEntityStatus;
import net.minecraft.network.play.server.S28PacketEffect;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Reports hurts, deaths, swings, critical hits and potion splashes to Duel info.
 *
 * <p>This runs on the client thread once the game has applied them.
 */
@Mixin(NetHandlerPlayClient.class)
public abstract class DuelNetHandlerMixin {
  @Inject(method = "handleEntityStatus", at = @At("TAIL"), require = 0)
  private void sui$duelStatus(S19PacketEntityStatus packet, CallbackInfo ci) {
    DuelPackets.status(packet);
  }

  @Inject(method = "handleAnimation", at = @At("TAIL"), require = 0)
  private void sui$duelAnimation(S0BPacketAnimation packet, CallbackInfo ci) {
    DuelPackets.animation(packet);
  }

  @Inject(method = "handleEffect", at = @At("TAIL"), require = 0)
  private void sui$duelEffect(S28PacketEffect packet, CallbackInfo ci) {
    DuelPackets.effect(packet);
  }
}
