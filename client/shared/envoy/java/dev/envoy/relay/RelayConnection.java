package dev.envoy.relay;

import java.lang.ref.WeakReference;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.util.Collections;
import java.util.Locale;
import java.util.Set;
import java.util.WeakHashMap;

import dev.envoy.net.RelayScope;

/**
 * Tracks the address and manager of the current connection attempt.
 */
public final class RelayConnection<M> {
    public static final class Attempt {
        private final String host;
        private final boolean tempoOnly;

        private Attempt(String address) {
            host = host(address);
            tempoOnly = RelayScope.isTempoOnly(address);
        }
    }

    /**
     * The managers of older connector threads, kept until they are garbage collected.
     */
    private final Set<M> boundManagers = Collections.newSetFromMap(new WeakHashMap<>());
    private Attempt attempt;
    private M manager;
    private boolean loggedIn;
    private boolean joined;
    private WeakReference<Object> playWorld;

    Attempt begin(String address) {
        clear();
        attempt = new Attempt(address);
        return attempt;
    }

    M cancel(Attempt owner) {
        if (owner == null || attempt != owner) return null;
        M active = activeManager();
        clear();
        return active;
    }

    void bind(Attempt owner, M connection) {
        if (owner == null || connection == null) return;
        boundManagers.add(connection);
        if (attempt == owner && manager == null) manager = connection;
    }

    boolean login(M connection) {
        if (connection == null) return false;
        if (manager != connection) return !boundManagers.contains(connection);
        loggedIn = true;
        return true;
    }

    /**
     * Join a connection.
     *
     * <p>CavePvP and Arcane Network share the input session and register channels normally.
     */
    boolean join(M connection) {
        if (connection == null || connection != manager || !loggedIn || joined) return false;
        joined = attempt.host != null || attempt.tempoOnly;
        return activeManager() != null;
    }

    boolean tempoOnlyPlay(M connection) {
        return joined && connection == manager && attempt.tempoOnly;
    }

    boolean close(M connection) {
        if (connection == null || manager != connection) return false;
        boolean wasActive = activeManager() != null;
        clear();
        return wasActive;
    }

    M activeManager() {
        return joined && attempt.host != null ? manager : null;
    }

    String activeHost() {
        return joined ? attempt.host : null;
    }

    /**
     * Returns the identity of the session.
     *
     * <p>Switching the server behind a proxy can keep this identity, but it must never keep the world itself alive.
     */
    Object playSession(M connection, Object world, SocketAddress remote, SocketAddress local) {
        if (!joined || manager != connection || world == null || !remotePeer(remote, local)) return null;
        if (playWorld == null || playWorld.get() != world) playWorld = new WeakReference<>(world);
        return playWorld;
    }

    void transferred(M connection) {
        if (connection == manager) playWorld = null;
    }

    private static boolean remotePeer(SocketAddress remote, SocketAddress local) {
        if (!(remote instanceof InetSocketAddress) || !(local instanceof InetSocketAddress)) return false;
        InetAddress peer = ((InetSocketAddress) remote).getAddress();
        InetAddress here = ((InetSocketAddress) local).getAddress();
        if (peer == null || here == null || peer.equals(here) || peer.isAnyLocalAddress() || peer.isLoopbackAddress()
                || peer.isLinkLocalAddress() || peer.isSiteLocalAddress() || peer.isMulticastAddress()) return false;
        // Java's test for site-local addresses misses unique local ones of IPv6 and the shared address space of IPv4
        byte[] bytes = peer.getAddress();
        if (bytes.length == 16) return (bytes[0] & 0xfe) != 0xfc;
        return bytes.length == 4 && (bytes[0] != 100 || (bytes[1] & 0xc0) != 0x40);
    }

    private void clear() {
        attempt = null;
        manager = null;
        loggedIn = false;
        joined = false;
        playWorld = null;
    }

    private static String host(String address) {
        if (!RelayScope.matches(address)) return null;
        int end = address.indexOf(':');
        if (end == -1) end = address.length();
        if (address.charAt(end - 1) == '.') end--;
        return address.substring(0, end).toLowerCase(Locale.ROOT);
    }
}
