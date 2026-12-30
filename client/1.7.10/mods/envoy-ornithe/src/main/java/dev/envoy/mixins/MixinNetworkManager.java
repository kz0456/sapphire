package dev.envoy.mixins;

import dev.sapphire.replay.ReplayState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.envoy.Envoy;
import dev.envoy.relay.RelayBridge;
import dev.envoy.relay.RelayRuleRuntime;
import dev.envoy.net.VesperNetwork;
import io.netty.channel.ChannelHandlerContext;
import io.netty.util.concurrent.GenericFutureListener;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.Packet;
import net.minecraft.network.play.client.C01PacketChatMessage;
import net.minecraft.network.play.client.C17PacketCustomPayload;
import dev.envoy.command.EnvoyCommand;
import dev.envoy.EnvoySettings;


@Mixin(NetworkManager.class)
public class MixinNetworkManager {
    @Inject(method = "channelInactive", at = @At("HEAD"), require = 0)
    private void envoy$clearConnection(ChannelHandlerContext context, CallbackInfo callback) {
        NetworkManager manager = (NetworkManager) (Object) this;
        try {
            RelayBridge.onClosed(manager);
            VesperNetwork.getInstance().onClosed(manager);
        } catch (Throwable failure) {
            Envoy.problem("connection end", failure);
        }
    }

    @Inject(method = "scheduleOutboundPacket(Lnet/minecraft/network/Packet;[Lio/netty/util/concurrent/GenericFutureListener;)V",
        at = @At("HEAD"), cancellable = true, require = 0)
    private void envoy$filterOutgoingPacket(Packet packet, GenericFutureListener[] listeners, CallbackInfo callback) {
        if (ReplayState.active) return;
        try {
            if (isBlockedHandshake(packet) || envoy$handleOutgoingChat(packet)) callback.cancel();
        } catch (Throwable failure) {
            Envoy.problem("client command", failure);
        }
    }

    @ModifyVariable(method = "dispatchPacket(Lnet/minecraft/network/Packet;[Lio/netty/util/concurrent/GenericFutureListener;)V",
        at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private Packet envoy$scopedBrand(Packet packet) {
        if (!(packet instanceof C17PacketCustomPayload) || ReplayState.active) return packet;
        return RelayBridge.brandPacket((NetworkManager) (Object) this, (C17PacketCustomPayload) packet);
    }

    private static boolean isBlockedHandshake(Packet packet) {
        if (!EnvoySettings.blockFreelookHandshake || !(packet instanceof C17PacketCustomPayload)) return false;
        return ((C17PacketCustomPayload) packet).getChannel().startsWith("freelook:");
    }

    private boolean envoy$handleOutgoingChat(Packet packet) {
        if (!(packet instanceof C01PacketChatMessage)) return false;
        String message = ((C01PacketChatMessage) packet).getMessage();
        return executeLocalCommand(message)
            || (RelayBridge.isActive((NetworkManager) (Object) this) && RelayRuleRuntime.interceptChat(message));
    }

    private static boolean executeLocalCommand(String message) {
        String command = message.trim();
        if (!command.equalsIgnoreCase("/envoy") && !command.toLowerCase().startsWith("/envoy ")) return false;
        String arguments = command.length() <= "/envoy".length() ? "" : command.substring("/envoy".length()).trim();
        EnvoyCommand.execute(arguments.isEmpty() ? new String[0] : arguments.split("\\s+"));
        return true;
    }
}
