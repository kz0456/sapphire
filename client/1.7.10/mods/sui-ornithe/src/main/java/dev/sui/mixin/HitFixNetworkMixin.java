package dev.sui.mixin;

import dev.sui.feature.hitfix.HitFixModule;
import io.netty.channel.ChannelHandlerContext;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.Packet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Tells HitFix's frame wait that the network thread queued a packet.
 */
@Mixin(NetworkManager.class)
public abstract class HitFixNetworkMixin {
  @Inject(method = "channelRead0(Lio/netty/channel/ChannelHandlerContext;Lnet/minecraft/network/Packet;)V", at = @At("TAIL"), require = 1)
  private void sui$hitFixQueued(ChannelHandlerContext context, Packet packet, CallbackInfo ci) {
    HitFixModule.packetQueued();
  }
}
