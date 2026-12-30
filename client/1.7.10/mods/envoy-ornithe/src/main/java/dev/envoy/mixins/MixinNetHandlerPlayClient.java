package dev.envoy.mixins;

import dev.envoy.Envoy;
import dev.envoy.module.team.HypixelTeamClient;
import dev.envoy.net.VesperNetwork;
import dev.envoy.net.VesperProtocol;
import dev.envoy.net.PublicVesper;
import dev.sapphire.replay.ReplayState;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.play.server.S01PacketJoinGame;
import net.minecraft.network.play.server.S02PacketChat;
import net.minecraft.network.play.server.S07PacketRespawn;
import net.minecraft.network.play.server.S3FPacketCustomPayload;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(NetHandlerPlayClient.class)
public abstract class MixinNetHandlerPlayClient {
    private static final Set<String> OBSERVED_CHANNELS =
        Collections.newSetFromMap(new ConcurrentHashMap<String, Boolean>());

    @Shadow public abstract NetworkManager getNetworkManager();

    @Inject(method = "handleJoinGame", at = @At("HEAD"), require = 1)
    private void envoy$joinPlay(S01PacketJoinGame packet, CallbackInfo callback) {
        if (!Minecraft.getMinecraft().isCallingFromMinecraftThread()) return;
        if (ReplayState.active) return;
        NetworkManager manager = getNetworkManager();
        Envoy.onJoinGame(manager);
        VesperNetwork vesper = VesperNetwork.getInstance();
        if (vesper.isCurrentConnection(manager)) vesper.onJoinDimension(packet.m_85613204());
    }

    @Inject(method = "handleRespawn", at = @At("HEAD"), require = 1)
    private void envoy$respawn(S07PacketRespawn packet, CallbackInfo callback) {
        if (!Minecraft.getMinecraft().isCallingFromMinecraftThread()) return;
        VesperNetwork vesper = VesperNetwork.getInstance();
        if (vesper.isCurrentConnection(getNetworkManager())) {
            vesper.onRespawn(packet.m_61351038());
        }
    }

    @Inject(method = "handleChat", at = @At("HEAD"), cancellable = true)
    private void envoy$hypixelStatus(S02PacketChat packet, CallbackInfo callback) {
        if (!Minecraft.getMinecraft().isCallingFromMinecraftThread()) return;
        try {
            if (HypixelTeamClient.chat((NetHandlerPlayClient) (Object) this, packet.m_02570234(), false)) {
                callback.cancel();
            }
        } catch (RuntimeException failure) {
            Envoy.problem("Hypixel status", failure);
        }
    }

    @Inject(method = "handleCustomPayload", at = @At("HEAD"), cancellable = true, require = 1)
    private void envoy$routeIncomingPayload(S3FPacketCustomPayload packet, CallbackInfo callback) {
        if (!Minecraft.getMinecraft().isCallingFromMinecraftThread()) return;
        NetworkManager manager = getNetworkManager();
        VesperNetwork vesper = VesperNetwork.getInstance();
        if (!manager.isChannelOpen() || !vesper.isCurrentConnection(manager)) return;
        try {
            String channel = packet.m_45175726();
            byte[] data = packet.m_98195067();
            if (VesperProtocol.REGISTER_CHANNEL.equals(channel)) vesper.onServerChannels(manager, data);
            if (PublicVesper.isChannel(channel) && vesper.receivePublic(manager, channel, data)) {
                callback.cancel();
                return;
            }
            if (VesperProtocol.NIMBUS_CHANNEL.equals(channel)) return;
            if (VesperProtocol.BRAND_CHANNEL.equals(channel)) vesper.onServerName();
            logFirstPayload(channel, data);
            PayloadKind kind = classify(channel);
            if (kind != PayloadKind.OTHER && dispatch(kind, data.clone())) callback.cancel();
        } catch (Throwable failure) {
            Envoy.problem("packet receive", failure);
        }
    }

    private static PayloadKind classify(String channel) {
        if (VesperProtocol.CHANNEL.equals(channel)) return PayloadKind.VESPER;
        if (channel.equalsIgnoreCase("badlion:mods") || channel.equalsIgnoreCase("badlion:modapi")) return PayloadKind.BEACON;
        if (channel.equalsIgnoreCase("apollo:json")) return PayloadKind.VESPER_JSON;
        return PayloadKind.OTHER;
    }

    private static boolean dispatch(PayloadKind kind, byte[] bytes) {
        switch (kind) {
            case BEACON:
                dev.envoy.rules.BeaconRules.parse(bytes);
                return false;
            case VESPER_JSON:
                for (dev.envoy.module.combat.CombatProtocol.Configurable setting : dev.envoy.rules.VesperJson.parse(bytes)) {
                    dev.envoy.module.combat.CombatModule.apply(setting);
                }
                return false;
            case VESPER:
                return VesperNetwork.getInstance().handleIncomingIfOwned(bytes);
            default:
                return false;
        }
    }

    private static void logFirstPayload(String channel, byte[] data) {
        if (!OBSERVED_CHANNELS.add(channel)) return;
        int size = data.length;
        String detail;
        if (channel.equalsIgnoreCase("REGISTER") || channel.equalsIgnoreCase("minecraft:register")) {
            detail = " channels: " + preview(data, 512);
        } else if (channel.equalsIgnoreCase("MC|Brand") || channel.equalsIgnoreCase("minecraft:brand")) {
            detail = " brand: " + preview(data, 128);
        } else if (size > 0 && !VesperProtocol.CHANNEL.equals(channel)) {
            detail = " preview: " + preview(data, 1200);
        } else {
            detail = "";
        }
        Envoy.LOGGER.info("[Channels] server sent plugin channel {} ({} bytes){}", channel, size, detail);
    }

    private static String preview(byte[] data, int limit) {
        int length = Math.min(data.length, limit);
        String text = new String(data, 0, length, StandardCharsets.UTF_8);
        StringBuilder safe = new StringBuilder(text.length());
        for (int index = 0; index < text.length(); index++) {
            char character = text.charAt(index);
            safe.append(character >= 32 && character < 127 ? character : ' ');
        }
        return safe.toString().trim();
    }

    private enum PayloadKind {
        VESPER, BEACON, VESPER_JSON, OTHER
    }
}
