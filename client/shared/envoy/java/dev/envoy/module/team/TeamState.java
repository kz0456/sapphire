package dev.envoy.module.team;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import dev.envoy.module.nametag.AdventureText;
import dev.envoy.module.waypoint.WaypointState;
import dev.sapphire.replay.HudValues;

public final class TeamState {
    private static final long INTERPOLATION_NANOS = 100_000_000L;

    public static final class Member {
        public final UUID uuid;
        public final double x, y, z;
        public final String world;
        public final boolean hasLocation;
        public final int markerArgb;
        public final List<AdventureText.Run> name;
        public final boolean nimbus;
        private final long received;
        private final long interpolationNanos;
        private final double fromX, fromY, fromZ;

        Member(UUID uuid, double x, double y, double z, String world, boolean hasLocation, int markerArgb,
               List<AdventureText.Run> name, Member old, long now, boolean nimbus) {
            this.uuid = uuid;
            this.x = x;
            this.y = y;
            this.z = z;
            this.world = world;
            this.hasLocation = hasLocation;
            this.markerArgb = markerArgb;
            this.name = name;
            this.nimbus = nimbus;
            received = now;
            boolean interpolate = hasLocation && old != null && old.hasLocation && Objects.equals(world, old.world);
            interpolationNanos = !interpolate ? 0L : nimbus ? now - old.received : INTERPOLATION_NANOS;
            fromX = !interpolate ? x : nimbus ? old.x : old.x(now);
            fromY = !interpolate ? y : nimbus ? old.y : old.y(now);
            fromZ = !interpolate ? z : nimbus ? old.z : old.z(now);
        }

        private double blend(long now) {
            if (interpolationNanos <= 0L) return 1.0D;
            return Math.max(0.0D, Math.min(1.0D, (now - received) / (double) interpolationNanos));
        }

        public double x(long now) { return fromX + (x - fromX) * blend(now); }
        public double y(long now) { return fromY + (y - fromY) * blend(now); }
        public double z(long now) { return fromZ + (z - fromZ) * blend(now); }

        /**
         * Whether the marker shows, which it does unless the teammate's world and the player's are both known and differ.
         */
        public boolean hasLocationInCurrentWorld() {
            return hasLocation && WaypointState.inCurrentWorld(world);
        }

        Member withoutLocation(long now) {
            return new Member(uuid, 0, 0, 0, null, false, markerArgb, name, null, now, nimbus);
        }
    }

    public static final class Update {
        final UUID uuid;
        final double x, y, z;
        final String world;
        final boolean hasLocation;
        final Integer color;
        final List<AdventureText.Run> name;

        public Update(UUID uuid, double x, double y, double z, String world, boolean hasLocation, Integer color, List<AdventureText.Run> name) {
            this.uuid = uuid;
            this.x = x;
            this.y = y;
            this.z = z;
            this.world = world;
            this.hasLocation = hasLocation;
            this.color = color;
            this.name = name;
        }
    }

    private static Map<UUID, Member> previous = Collections.emptyMap();
    private static volatile List<Member> snapshot = Collections.emptyList();
    private TeamState() { }

    public static synchronized void update(List<Update> updates, boolean nimbus) {
        long now = HudValues.gameNanos();
        Map<UUID, Member> next = new LinkedHashMap<>();
        for (Update update : updates) {
            Member old = next.get(update.uuid);
            if (old == null) old = previous.get(update.uuid);
            int color = update.color != null ? update.color : old == null ? 0xFFFFFFFF : old.markerArgb;
            List<AdventureText.Run> name = update.name != null ? Collections.unmodifiableList(update.name)
                : old == null ? Collections.<AdventureText.Run>emptyList() : old.name;
            next.put(update.uuid, new Member(update.uuid, update.x, update.y, update.z, update.world,
                update.hasLocation, color, name, old, now, nimbus));
        }
        previous = next;
        snapshot = Collections.unmodifiableList(new ArrayList<>(next.values()));
    }

    /**
     * Invoked when the client loads another world. Keeps the roster and its colors but drops every last location.
     */
    public static synchronized void clearLocations() {
        if (previous.isEmpty()) return;
        long now = HudValues.gameNanos();
        Map<UUID, Member> next = new LinkedHashMap<>();
        for (Member member : previous.values()) next.put(member.uuid, member.hasLocation ? member.withoutLocation(now) : member);
        previous = next;
        snapshot = Collections.unmodifiableList(new ArrayList<>(next.values()));
    }

    public static synchronized void reset() {
        previous = Collections.emptyMap();
        snapshot = Collections.emptyList();
    }

    public static List<Member> members() { return snapshot; }
}
