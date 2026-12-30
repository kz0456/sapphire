package dev.envoy.module.waypoint;

import dev.sapphire.text.T;
import com.google.protobuf.Any;
import com.google.protobuf.Message;
import dev.envoy.net.VesperNetwork;
import dev.envoy.net.PublicVesper;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * The temporary labels of a server.
 *
 * <p>The IDs of markers, UUIDs of pings and names of permanent waypoints are independent.
 */
public final class VesperMarkers {
    private static final VesperMarkers MARKERS = new VesperMarkers();
    private static final VesperMarkers PINGS = new VesperMarkers();
    private static final long ONE_MINUTE = TimeUnit.MINUTES.toNanos(1);
    private final Map<String, Entry> entries = new LinkedHashMap<>();
    private boolean enabled = true;

    private static final class Entry {
        final WaypointState.Waypoint point;
        final long expires;
        final double x, y, z;

        /**
         * Whether the player was seen more than 5 m away since the marker was shown.
         */
        boolean left;
        Entry(WaypointState.Waypoint point, long expires, double x, double y, double z) {
            this.point = point;
            this.x = x;
            this.y = y;
            this.z = z;
            this.expires = expires;
        }
    }

    static void register(VesperNetwork network) {
        network.register("sapphire.apollo.marker.v1.DisplayMarkerMessage", MARKERS::display);
        network.register("sapphire.apollo.marker.v1.RemoveMarkerMessage", MARKERS::remove);
        network.register("sapphire.apollo.marker.v1.ResetMarkersMessage", ignored -> MARKERS.entries.clear());
        network.register("sapphire.apollo.pingmarker.v1.DisplayPlayerPingMessage", PINGS::display);
        network.register("sapphire.apollo.pingmarker.v1.RemovePlayerPingMessage", PINGS::remove);
        network.register("sapphire.apollo.pingmarker.v1.ResetPlayerPingMessage", ignored -> PINGS.entries.clear());
    }

    public static boolean configure(String module, boolean enabled) {
        VesperMarkers target;
        if ("marker".equals(module)) target = MARKERS;
        else if ("pingmarker".equals(module)) target = PINGS;
        else return false;
        target.enabled = enabled;
        if (!enabled) target.entries.clear();
        return true;
    }

    static void clear() {
        MARKERS.entries.clear();
        PINGS.entries.clear();
    }

    static void tick(long now) {
        MARKERS.entries.values().removeIf(entry -> now - entry.expires >= 0);
        PINGS.entries.values().removeIf(entry -> now - entry.expires >= 0);
    }

    static void reachedRally(double x, double y, double z) {
        if (isEmpty()) return;
        MARKERS.removeReached(x, y, z);
        PINGS.removeReached(x, y, z);
    }

    /**
     * Remove the markers the player reached.
     *
     * <p>As with rally waypoints, only arriving from more than 5 m away clears one, so its caller still sees it.
     */
    private void removeReached(double x, double y, double z) {
        entries.values().removeIf(entry -> {
            if (!entry.point.isServerRally() || !WaypointState.inCurrentWorld(entry.point)) return false;
            if (WaypointState.withinReach(x - entry.x, y - entry.y, z - entry.z)) return entry.left;
            entry.left = true;
            return false;
        });
    }

    public static boolean isEmpty() {
        return MARKERS.entries.isEmpty() && PINGS.entries.isEmpty();
    }

    public static void appendTo(List<WaypointState.Waypoint> points) {
        for (Entry entry : MARKERS.entries.values()) points.add(entry.point);
        for (Entry entry : PINGS.entries.values()) points.add(entry.point);
    }

    private static Object field(Message message, String name) {
        return message.getField(message.getDescriptorForType().findFieldByName(name));
    }

    private static Message child(Message message, String name) {
        if (message == null) return null;
        com.google.protobuf.Descriptors.FieldDescriptor key = message.getDescriptorForType().findFieldByName(name);
        return message.hasField(key) ? (Message) message.getField(key) : null;
    }

    private String id(Message message) {
        if (this == MARKERS) return (String) field(message, "id");
        Message uuid = child(message, "id");
        return uuid == null ? "" : new java.util.UUID((Long) field(uuid, "high64"), (Long) field(uuid, "low64")).toString();
    }

    private void remove(Any message) throws IOException {
        entries.remove(id(PublicVesper.unpack(message)));
    }

    private void display(Any envelope) throws IOException {
        if (!enabled) return;
        Message message = PublicVesper.unpack(envelope);
        Message location = child(message, "location");
        if (location == null) return;
        String id = id(message);
        double x = (Double) field(location, "x");
        double y = (Double) field(location, "y");
        double z = (Double) field(location, "z");
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return;
        String label;
        Message color;
        if (this == MARKERS) {
            String owner = (String) field(message, "owner_name");
            label = owner.isEmpty() ? id : owner;
            Message flag = child(message, "flag");
            color = null;
            for (String kind : new String[] { "normal", "danger", "info", "interest" }) {
                Message value = child(flag, kind);
                if (value != null) {
                    color = child(value, "color");
                    if (!"normal".equals(kind)) label = label + " (" + kind + ")";
                    break;
                }
            }
        } else {
            label = (String) field(message, "type");
            color = child(message, "color");
        }
        if (label.isEmpty()) label = T.t(this == MARKERS ? "Marker" : "Ping");
        int argb = color == null ? 0xFFFFFFFF : (Integer) field(color, "color");
        Message duration = child(message, "duration");
        long lifetime = ONE_MINUTE;
        if (duration != null) {
            long seconds = (Long) field(duration, "seconds");
            int nanos = (Integer) field(duration, "nanos");
            lifetime = seconds < 0 ? 0 : TimeUnit.SECONDS.toNanos(Math.min(315576000L, seconds)) + nanos;
            if (lifetime <= 0) {
                entries.remove(id);
                return;
            }
        }
        boolean rally = WaypointState.isRally(label) || WaypointState.isRally(id);
        if (rally) {
            entries.values().removeIf(entry -> entry.point.isServerRally());
            if (!WaypointState.isRally(label)) label = "Rally " + label;
        }
        WaypointState.Waypoint point = new WaypointState.Waypoint(label, (int) Math.floor(x), y,
            (int) Math.floor(z), argb, false, null, false, true, (String) field(location, "world"), true);
        entries.put(id, new Entry(point, System.nanoTime() + lifetime, x, y, z));
    }
}
