package dev.envoy.net;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import com.google.protobuf.Any;
import com.google.protobuf.ByteString;

import dev.envoy.Envoy;
import dev.envoy.SapphireHost;
import dev.envoy.relay.RelayBridge;
import dev.envoy.module.combat.CombatModule;
import dev.envoy.module.combat.CombatState;
import dev.envoy.module.events.EnvoyEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.network.NetworkManager;

public final class VesperNetwork {
    private static final VesperNetwork INSTANCE = new VesperNetwork();
    private static final String CHANNEL_SEPARATOR = "\0";
    private static final Set<String> REPORTED_INCOMING = concurrentSet();

    private final Map<String, VesperPacketHandler> routes = new ConcurrentHashMap<>();
    private final Set<String> sapphirePassThrough = concurrentSet();
    private NetworkManager registrationTarget;
    private String pendingRegistration;
    private NetworkManager playConnection;
    private static final long PROXY_MOVE_WINDOW_MILLIS = 5000L;
    private volatile long respawnAt;
    private volatile boolean loginNameSeen;
    private volatile boolean nameIsRepeated;
    private volatile long joinedAt;
    private volatile long lastRespawnAt;
    private volatile long forgotAt;

    /**
     * The player's dimension as last set by the server on join or respawn, and whether the last respawn changed it.
     */
    private volatile int dimension;
    private volatile boolean lastRespawnChangedWorld;

    /**
     * The longest time between two respawns that count as one move.
     *
     * <p>BungeeCord and Velocity move a player on 1.8 to another server with two respawns right after each other.
     */
    private static final long DOUBLE_RESPAWN_MILLIS = 1500L;

    /**
     * The time during which a server may send its name more than once while the player logs in.
     *
     * <p>Only later repeats mean that the name is animated.
     */
    private static final long LOGIN_SETTLE_MILLIS = 15000L;
    private boolean logAllIncoming = true;

    private VesperNetwork() {
    }

    public static VesperNetwork getInstance() {
        return INSTANCE;
    }

    public void register(String messageType, VesperPacketHandler handler) {
        routes.put(messageType, handler);
    }

    public void setLogAllIncoming(boolean logAllIncoming) {
        this.logAllIncoming = logAllIncoming;
    }

    public synchronized void onConnect(NetworkManager manager) {
        if (RelayBridge.onLogin(manager)) {
            registrationTarget = manager;
            pendingRegistration = null;
        }
    }

    public synchronized void onJoinGame(NetworkManager manager) {
        if (!isCurrentConnection(manager)) return;
        if (playConnection != manager) {
            dev.envoy.rules.ServerRules.reset();
            CombatModule.resetFeatures();
        } else RelayBridge.onTransfer(manager);
        playConnection = manager;
        forgetServer(null);
        respawnAt = 0L;
        lastRespawnAt = 0L;
        joinedAt = System.currentTimeMillis();
        // the join already forgot the last server, so respawns while the player logs in are not a move
        forgotAt = joinedAt;
        loginNameSeen = false;
        nameIsRepeated = false;
        if (registrationTarget == manager) {
            registrationTarget = null;
            if (!RelayBridge.onJoinGame(manager)) announceChannels(manager);
        }
        if (pendingRegistration != null && publicConnection(manager) && !RelayBridge.isActive(manager)) {
            registerPublic(manager, pendingRegistration);
        } else announcePublic(manager);
        pendingRegistration = null;
    }

    public void onDisconnect() {
        dev.envoy.rules.ServerRules.reset();
        CombatState.clearServer();
        CombatModule.resetFeatures();
        dev.envoy.module.staff.StaffState.clear();
        Envoy.LOGGER.info("[Vesper] disconnected from the server");
    }

    /**
     * Clear the state of a connection or an unfinished login.
     */
    public void onClosed(NetworkManager manager) {
        Minecraft.getMinecraft().addScheduledTask(() -> forgetClosedConnection(manager));
    }

    private synchronized void forgetClosedConnection(NetworkManager manager) {
        if (manager == null) return;
        boolean wasLoggingIn = manager == registrationTarget;
        if (wasLoggingIn) registrationTarget = null;
        if (manager != playConnection && (!wasLoggingIn || playConnection != null)) return;
        playConnection = null;
        Envoy.onDisconnect();
        forgetServer("the connection ended");
    }

    public synchronized boolean isCurrentConnection(NetworkManager manager) {
        return manager != null && manager == (registrationTarget == null ? playConnection : registrationTarget);
    }

    /**
     * Invoked when the player respawns.
     *
     * <p>Dying and changing the dimension cause this too, so it says nothing by itself. See {@link #onServerName()}.
     */
    public void onRespawn(int newDimension) {
        long now = System.currentTimeMillis();
        respawnAt = now;
        boolean changedWorld = newDimension != dimension;
        dimension = newDimension;
        // The client drops its world here. Keep the teammates but not where they were: the server sends that again.
        if (changedWorld) dev.envoy.module.team.TeamState.clearLocations();
        // two respawns right after each other are no sign of another server if the first one is into another dimension.
        // Spigot respawns a player that way after every death and on every teleport to another world of the same kind.
        // a move by a proxy is recognized by the name of the next server instead, see onServerName
        if (now - lastRespawnAt < DOUBLE_RESPAWN_MILLIS && (changedWorld || lastRespawnChangedWorld)) {
            RelayBridge.onTransfer(playConnection);
        }
        lastRespawnAt = now;
        lastRespawnChangedWorld = changedWorld;
    }

    /**
     * Invoked with the dimension the server put the player in when they joined.
     */
    public void onJoinDimension(int joinedDimension) {
        dimension = joinedDimension;
        lastRespawnChangedWorld = false;
    }

    /**
     * Invoked when a server sends its name, which happens once when a player logs in.
     *
     * <p>A name right after a respawn means that a proxy moved the player to another server, as BungeeCord sends no new
     * join for that. A server that also sends its name at other times, which is an animated name, is not judged this
     * way.
     */
    public void onServerName() {
        if (!loginNameSeen) {
            loginNameSeen = true;
            return;
        }
        boolean afterRespawn = System.currentTimeMillis() - respawnAt < PROXY_MOVE_WINDOW_MILLIS;
        respawnAt = 0L;
        if (!afterRespawn) {
            if (System.currentTimeMillis() - joinedAt > LOGIN_SETTLE_MILLIS) nameIsRepeated = true;
        } else if (!nameIsRepeated) forgetMove("a proxy moved the player to another server");
    }

    /**
     * Remove what the last server showed, such as name tags, staff mode, waypoints and team members.
     *
     * <p>The next server only sends what it wants to change, so nothing else would remove these. The rules about allowed
     * mods are kept, as a proxy may have sent them once for the whole network. Dropping them on a move between its
     * servers would turn disallowed mods back on.
     */

    /**
     * A move is forgotten once, so what the new server sends straight after is not thrown away again. The player's
     * world stays known: the new server sends its own as soon as it sees the client, and until then a
     * wrong guess here must not hide its teammates and waypoints.
     */
    private void forgetMove(String reason) {
        RelayBridge.onTransfer(playConnection);
        long now = System.currentTimeMillis();
        if (now - forgotAt < 5000L) return;
        forgotAt = now;
        dev.envoy.module.team.HypixelTeamClient.transferred(playConnection);
        String world = dev.envoy.module.waypoint.WaypointState.currentWorld;
        forgetServer(reason);
        dev.envoy.module.waypoint.WaypointState.currentWorld = world;
        announcePublic(playConnection);
    }

    private static void forgetServer(String reason) {
        dev.envoy.module.staff.StaffState.clear();
        dev.envoy.module.nametag.NametagState.resetAll();
        dev.envoy.module.team.TeamState.reset();
        dev.envoy.module.waypoint.WaypointState.resetConnection();
        dev.envoy.module.beam.BeamState.resetAll();
        dev.envoy.module.border.BorderState.resetAll();
        dev.envoy.module.cooldown.CooldownState.resetAll();
        dev.envoy.module.hologram.HologramState.resetAll();
        dev.envoy.module.notification.NotificationState.resetAll();
        dev.envoy.module.tntcountdown.TntCountdownState.clear();
        dev.envoy.module.coloredfire.ColoredFireState.resetAll();
        if (reason != null) Envoy.LOGGER.info("[Vesper] forgot the last server's state: {}", reason);
    }

    public void handleNimbusPublicMessage(String canonicalType, ByteString value) {
        String type = VesperProtocol.sapphireType(canonicalType);
        if (type == null || !routes.containsKey(type)) return;
        Any envelope = Any.newBuilder().setTypeUrl(VesperProtocol.TYPE_URL_PREFIX + canonicalType).setValue(value).build();
        dispatch(envelope, type, envelope.getSerializedSize());
    }

    public boolean handleIncomingIfOwned(byte[] payload) {
        if (!SapphireHost.isSapphire()) {
            handleIncoming(payload);
            return true;
        }
        Any envelope = parseSilently(payload);
        if (envelope == null) return false;

        String type = VesperProtocol.messageType(envelope.getTypeUrl());
        if (!isEnvoyOwned(type)) {
            if (sapphirePassThrough.add(type)) Envoy.LOGGER.info("[Vesper] left to Sapphire Client: {}", type);
            return false;
        }
        dispatch(envelope, type, payload.length);
        return true;
    }

    public void handleIncoming(byte[] payload) {
        final Any envelope;
        try {
            envelope = Any.parseFrom(payload);
        } catch (Exception failure) {
            Envoy.LOGGER.warn("[Vesper] unreadable payload ({} bytes): {}", payload.length, failure.toString());
            return;
        }
        dispatch(envelope, VesperProtocol.messageType(envelope.getTypeUrl()), payload.length);
    }

    private void announceChannels(NetworkManager manager) {
        String[] advertised = advertisedChannels();
        if (manager == null || advertised.length == 0) return;
        String channels = String.join(CHANNEL_SEPARATOR, advertised);
        VesperProtocol.sendPayload(manager, VesperProtocol.REGISTER_CHANNEL, channels.getBytes(StandardCharsets.UTF_8));
        Envoy.LOGGER.info("[Vesper] announced channels to the server: {}", channels.replace(CHANNEL_SEPARATOR, ", "));
    }

    private boolean publicConnection(NetworkManager manager) {
        return manager != null && manager == playConnection && isCurrentConnection(manager)
            && manager.isChannelOpen() && !manager.isLocalChannel();
    }

    /**
     * Announce the public channels.
     *
     * <p>Some proxies forward the traffic of a server without its REGISTER.
     */
    private void announcePublic(NetworkManager manager) {
        if (!publicConnection(manager) || RelayBridge.isActive(manager)) return;
        registerPublic(manager, VesperProtocol.NIMBUS_CHANNEL + "\0" + PublicVesper.JSON);
    }

    public synchronized void onServerChannels(NetworkManager manager, byte[] payload) {
        if (manager != null && manager == registrationTarget) {
            String reply = PublicVesper.registration(payload);
            if (!reply.isEmpty()) pendingRegistration = reply;
            return;
        }
        if (!publicConnection(manager)) return;
        if (RelayBridge.isActive(manager)) {
            RelayBridge.onServerChannels(manager, payload);
            return;
        }
        String reply = PublicVesper.registration(payload);
        if (!reply.isEmpty()) registerPublic(manager, reply);
    }

    private static void registerPublic(NetworkManager manager, String channels) {
        VesperProtocol.sendPayload(manager, VesperProtocol.REGISTER_CHANNEL, channels.getBytes(StandardCharsets.UTF_8));
        VesperProtocol.sendPayload(manager, VesperProtocol.NIMBUS_CHANNEL, VesperProtocol.gameHandshake());
    }

    public boolean receivePublic(NetworkManager manager, String channel, byte[] payload) {
        if (!publicConnection(manager)) return false;
        try {
            Any envelope = PublicVesper.decode(channel, payload);
            if (envelope == null) return false;
            if (RelayBridge.isActive(manager)) {
                return RelayBridge.receive(manager, envelope);
            }
            handleNimbusPublicMessage(VesperProtocol.messageType(envelope.getTypeUrl()), envelope.getValue());
            return true;
        } catch (java.io.IOException | RuntimeException malformed) {
            // older servers can also send plain JSON settings without an Any envelope
            return false;
        }
    }

    private String[] advertisedChannels() {
        if (SapphireHost.isSapphire()) return new String[0];
        return new String[] { VesperProtocol.CHANNEL, EnvoyEvents.CHANNEL };
    }

    private void dispatch(Any envelope, String type, int byteCount) {
        if (logAllIncoming && REPORTED_INCOMING.add(type)) {
            Envoy.LOGGER.info("[Vesper] received {} ({} bytes), further messages of this type are not logged", type, byteCount);
        }
        VesperPacketHandler destination = routes.get(type);
        if (destination == null) return;
        try {
            destination.handle(envelope);
        } catch (Exception failure) {
            Envoy.LOGGER.error("[Vesper] error in the handler for {}", type, failure);
        }
    }

    private static Any parseSilently(byte[] payload) {
        try {
            return Any.parseFrom(payload);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static boolean isEnvoyOwned(String type) {
        return CombatModule.OVERRIDE.equals(type)
            || CombatModule.RESET.equals(type);
    }

    private static Set<String> concurrentSet() {
        return Collections.newSetFromMap(new ConcurrentHashMap<String, Boolean>());
    }
}
