package dev.envoy.relay;

import dev.sapphire.text.T;
import java.nio.charset.StandardCharsets;

import com.google.protobuf.Any;
import com.google.protobuf.ByteString;

import dev.envoy.Envoy;
import dev.envoy.mixins.RelayNetworkManagerAccessor;
import io.netty.channel.Channel;
import dev.envoy.net.RelayScope;
import dev.envoy.net.VesperNetwork;
import dev.envoy.net.VesperProtocol;
import io.netty.buffer.Unpooled;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.PacketBuffer;
import net.minecraft.network.play.client.C17PacketCustomPayload;
import net.minecraft.util.ChatComponentText;

public final class RelayBridge {
    private static final RelayConnection<NetworkManager> CONNECTION = new RelayConnection<>();

    /**
     * Changed on the game thread.
     */
    private static volatile NetworkManager servicesConnection;

    private RelayBridge() { }

    public static boolean isActive() {
        synchronized (CONNECTION) {
            return isPlay(CONNECTION.activeManager());
        }
    }

    public static boolean isActive(NetworkManager manager) {
        synchronized (CONNECTION) {
            return manager == CONNECTION.activeManager() && isPlay(manager);
        }
    }

    static Object playSession(NetworkManager manager, Object world) {
        synchronized (CONNECTION) {
            if (!isPlay(manager)) return null;
            if (!CONNECTION.tempoOnlyPlay(manager) && (manager != servicesConnection || !RelayRules.active())) return null;
            Channel channel = ((RelayNetworkManagerAccessor) manager).relay$getChannel();
            if (channel == null || !channel.isActive()) return null;
            return CONNECTION.playSession(manager, world, channel.remoteAddress(), channel.localAddress());
        }
    }

    public static void onTransfer(NetworkManager manager) {
        synchronized (CONNECTION) {
            CONNECTION.transferred(manager);
        }
    }

    public static String host() {
        synchronized (CONNECTION) {
            return isPlay(CONNECTION.activeManager()) ? CONNECTION.activeHost() : null;
        }
    }

    public static RelayConnection.Attempt beginAttempt(String address) {
        NetworkManager previous;
        RelayConnection.Attempt attempt;
        synchronized (CONNECTION) {
            previous = CONNECTION.activeManager();
            // without the add-on, Elevate is joined like any other server
            attempt = CONNECTION.begin(RelayLink.get().present() || RelayScope.isTempoOnly(address) ? address : null);
            if (previous != null) RelayLink.get().stop();
        }
        scheduleDisconnect(previous);
        return attempt;
    }

    public static void cancelAttempt(RelayConnection.Attempt attempt) {
        NetworkManager previous;
        synchronized (CONNECTION) {
            previous = CONNECTION.cancel(attempt);
            if (previous != null) RelayLink.get().stop();
        }
        scheduleDisconnect(previous);
    }

    public static void bind(RelayConnection.Attempt attempt, NetworkManager manager) {
        synchronized (CONNECTION) {
            CONNECTION.bind(attempt, manager);
        }
    }

    public static boolean onLogin(NetworkManager manager) {
        synchronized (CONNECTION) {
            return manager != null && manager.isChannelOpen() && CONNECTION.login(manager);
        }
    }

    public static boolean onJoinGame(NetworkManager manager) {
        synchronized (CONNECTION) {
            if (!isPlay(manager)) return false;
            if (manager == CONNECTION.activeManager()) return true;
            if (!CONNECTION.join(manager)) return false;
        }
        onGameThread(() -> notifyConnected(manager));
        return true;
    }

    public static void onClosed(NetworkManager manager) {
        boolean wasActive;
        synchronized (CONNECTION) {
            wasActive = CONNECTION.close(manager);
            if (wasActive) RelayLink.get().stop();
        }
        if (wasActive) scheduleDisconnect(manager);
    }

    public static void send(String canonicalMessageType, ByteString value) {
        if (!Minecraft.getMinecraft().isCallingFromMinecraftThread()) return;
        NetworkManager manager = servicesConnection;
        if (isActive(manager)) sendMessage(manager, canonicalMessageType, value);
    }

    public static void onServerChannels(NetworkManager manager, byte[] payload) {
        if (!isActive(manager) || dev.envoy.net.PublicVesper.registration(payload).isEmpty()) return;
        onGameThread(() -> {
            if (servicesConnection == manager && isActive(manager)) {
                onTransfer(manager);
                announceClient(manager);
            }
        });
    }

    public static void abort(String reason) {
        NetworkManager manager = servicesConnection;
        if (!isActive(manager)) return;

        Channel channel = ((RelayNetworkManagerAccessor) manager).relay$getChannel();
        if (channel == null) return;
        String message = reason == null || reason.isEmpty() ? T.t("Could not apply Elevate's rules.") : reason;
        // a packet handler on the main thread can hold the lock of the task queue while Netty needs it
        channel.eventLoop().execute(() -> {
            if (servicesConnection == manager && isActive(manager)) {
                manager.closeChannel(new ChatComponentText(message));
            }
        });
    }

    public static boolean receive(NetworkManager manager, Any message) {
        if (!isActive(manager)) return false;
        if (message != null) onGameThread(() -> dispatch(manager, message));
        return true;
    }

    public static C17PacketCustomPayload brandPacket(NetworkManager manager, C17PacketCustomPayload packet) {
        if (!VesperProtocol.BRAND_CHANNEL.equals(packet.getChannelName()) || !isActive(manager)) return packet;
        return new C17PacketCustomPayload(VesperProtocol.BRAND_CHANNEL,
            new PacketBuffer(Unpooled.buffer()).writeString(RelayLink.get().brand()));
    }

    private static boolean isPlay(NetworkManager manager) {
        return manager != null && manager.isChannelOpen() && manager.getNetHandler() instanceof NetHandlerPlayClient;
    }

    private static void notifyConnected(NetworkManager manager) {
        if (!isActive(manager)) return;
        if (servicesConnection != null) notifyDisconnected(servicesConnection);

        announceClient(manager);

        synchronized (CONNECTION) {
            if (manager != CONNECTION.activeManager() || !isPlay(manager)) return;
            servicesConnection = manager;
            RelayServices.onConnected(CONNECTION.activeHost());
        }
    }

    private static void scheduleDisconnect(NetworkManager manager) {
        if (manager != null) onGameThread(() -> notifyDisconnected(manager));
    }

    private static void announceClient(NetworkManager manager) {
        sendPacket(manager, VesperProtocol.REGISTER_CHANNEL, VesperProtocol.NIMBUS_CHANNEL.getBytes(StandardCharsets.UTF_8));
        sendMessage(manager, VesperProtocol.PLAYER_HANDSHAKE, RelayLink.get().handshake());
    }

    private static void notifyDisconnected(NetworkManager manager) {
        if (servicesConnection != manager) return;
        servicesConnection = null;
        RelayServices.onDisconnected();
    }

    private static void dispatch(NetworkManager manager, Any message) {
        if (servicesConnection != manager || !isActive(manager)) return;

        String canonicalType = VesperProtocol.messageType(message.getTypeUrl());
        ByteString value = message.getValue();
        if (!RelayServices.receive(canonicalType, value) && isActive(manager)) {
            VesperNetwork.getInstance().handleNimbusPublicMessage(canonicalType, value);
        }
    }

    private static void sendMessage(NetworkManager manager, String canonicalType, ByteString value) {
        Any message = VesperProtocol.packNimbusMessage(canonicalType, value);
        if (message != null) sendPacket(manager, VesperProtocol.NIMBUS_CHANNEL, message.toByteArray());
    }

    private static void sendPacket(NetworkManager manager, String channel, byte[] payload) {
        synchronized (CONNECTION) {
            if (manager != CONNECTION.activeManager() || !isPlay(manager)) return;
            manager.sendPacket(new C17PacketCustomPayload(channel, new PacketBuffer(Unpooled.wrappedBuffer(payload))));
        }
    }

    private static void onGameThread(Runnable action) {
        Minecraft.getMinecraft().addScheduledTask(() -> {
            try {
                action.run();
            } catch (RuntimeException failure) {
                Envoy.problem("Elevate connection", failure);
            }
        });
    }
}
