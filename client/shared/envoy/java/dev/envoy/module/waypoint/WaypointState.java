package dev.envoy.module.waypoint;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * The state shared by the handlers for Apollo waypoints and the renderer. This is thread-safe.
 */
public final class WaypointState {
    /**
     * The optional display options sent by the server.
     *
     * <p>Without them, a waypoint follows the player's settings.
     */
    public static final class Style {
        public final boolean showText, showDistance, onlyLookingNear, showIcon, boxBorder, textShadow;
        public final float iconScale, labelScale, padding;

        public Style(boolean showText, boolean showDistance, boolean onlyLookingNear, boolean showIcon, boolean boxBorder,
              boolean textShadow, float iconScale, float labelScale, float padding) {
            this.showText = showText;
            this.showDistance = showDistance;
            this.onlyLookingNear = onlyLookingNear;
            this.showIcon = showIcon;
            this.boxBorder = boxBorder;
            this.textShadow = textShadow;
            this.iconScale = iconScale;
            this.labelScale = labelScale;
            this.padding = padding;
        }
    }

    public static final class Waypoint {
        public final String name;
        public final int x;
        public final int y;
        public final int z;
        public final int colorArgb;
        public final double markerY;
        public final boolean showBeam;
        public final boolean showText;
        public final boolean showDistance;
        public final boolean preventRemoval;
        public final Style style;
        public volatile boolean hidden;

        /**
         * Whether it was drawn at least once.
         *
         * <p>A recording never reveals places of the player that were not on the screen.
         */
        public boolean seen;
        public final String world;
        final boolean nimbus;
        private final boolean serverRally;

        public Waypoint(String name, int x, int y, int z, int colorArgb, boolean showBeam,
                        Style style, boolean hidden, boolean preventRemoval, String world) {
            this(name, x, y, z, colorArgb, showBeam, style, hidden, preventRemoval, world, false);
        }

        public Waypoint(String name, int x, double y, int z, int colorArgb, boolean showBeam,
                 Style style, boolean hidden, boolean preventRemoval, String world, boolean nimbus) {
            this.name = name;
            this.x = x;
            this.y = (int) Math.floor(y);
            this.z = z;
            this.colorArgb = colorArgb;
            this.showBeam = showBeam;
            this.showText = style == null || style.showText;
            this.showDistance = style == null || style.showDistance;
            this.hidden = hidden;
            this.preventRemoval = preventRemoval;
            this.style = style;
            this.world = world;
            this.nimbus = nimbus;
            this.serverRally = nimbus && isRally(name);
            // rallies mark the feet of the caller, so keep fractional heights on slabs and stairs
            this.markerY = serverRally ? y : this.y + 1.6D;
        }

        public boolean isServerRally() { return serverRally; }

        public boolean usesNimbusRules() { return nimbus; }
    }

    private static final Pattern RALLY = Pattern.compile("(?i)\\brally(?:\\s*point)?\\b");
    private static Waypoint rally;

    /**
     * Whether the player was seen more than 5 m from the rally since it was set.
     */
    private static boolean rallyLeft;

    private static final Map<Key, Waypoint> ACTIVE = new LinkedHashMap<>();
    private static volatile Collection<Waypoint> snapshot = Collections.emptyList();
    public static volatile String currentWorld;

    private WaypointState() { }

    public static boolean inCurrentWorld(Waypoint waypoint) {
        return waypoint.nimbus ? inNimbusWorld(waypoint.world) : inCurrentWorld(waypoint.world);
    }

    public static boolean inCurrentWorld(String required) {
        String actual = currentWorld;
        return isUnspecified(required) || isUnspecified(actual) || required.equals(actual);
    }

    private static boolean isUnspecified(String value) {
        return value == null || value.length() == 0;
    }

    public static boolean inNimbusWorld(String required) {
        return isUnspecified(required) || required.equals(currentWorld);
    }

    private static String normalizeWorld(String value) {
        return value == null ? "" : value;
    }

    static boolean isRally(String name) {
        return RALLY.matcher(name.replaceAll("\u00a7.", "")).find();
    }

    public static synchronized void display(Waypoint waypoint) {
        Key key = new Key(waypoint);
        // A new server rally supersedes the previous one, even if the caller or world changed. The server decides when
        // it ends.
        if (waypoint.isServerRally()) {
            if (rally != null) ACTIVE.remove(new Key(rally), rally);
            rally = waypoint;
            rallyLeft = false;
        } else if (waypoint.nimbus && ACTIVE.containsKey(key)) return;
        ACTIVE.put(key, waypoint);
        publish();
    }

    /**
     * Remove the rally of the server if the player arrived at it.
     *
     * <p>The caller and anyone standing with them still see it until they were more than 5 m away. Local waypoints called
     * "Rally" are kept.
     */
    static synchronized void reachedRally(double x, double y, double z) {
        if (rally == null || !inCurrentWorld(rally)) return;
        if (!withinReach(x - rally.x - 0.5, y - rally.y, z - rally.z - 0.5)) {
            rallyLeft = true;
        } else if (rallyLeft) {
            ACTIVE.remove(new Key(rally), rally);
            publish();
            dev.envoy.Envoy.LOGGER.info("[Waypoint] arrived at the rally");
        }
    }

    static boolean withinReach(double dx, double dy, double dz) {
        return dx * dx + dy * dy + dz * dz <= 25.0;
    }

    static synchronized void removeNamed(String name, boolean nimbus) {
        if (ACTIVE.values().removeIf(point -> point.nimbus == nimbus && point.name.equals(name))) publish();
    }

    /**
     * Remove a waypoint.
     *
     * <p>Confirming this must never affect a replacement that was sent while the confirmation was open.
     */
    public static synchronized boolean remove(Waypoint waypoint) {
        if (waypoint.preventRemoval || !ACTIVE.remove(new Key(waypoint), waypoint)) return false;
        publish();
        return true;
    }

    static synchronized void reset(boolean nimbus) {
        if (ACTIVE.values().removeIf(point -> point.nimbus == nimbus)) publish();
    }

    public static synchronized void resetAll() {
        ACTIVE.clear();
        publish();
    }

    /**
     * Replace all borders with the recorded ones of a replay.
     */
    public static synchronized void replay(Collection<Waypoint> points) {
        VesperMarkers.clear();
        ACTIVE.clear();
        rally = null;
        snapshot = Collections.unmodifiableList(new ArrayList<>(points));
    }

    public static synchronized void resetConnection() {
        VesperMarkers.clear();
        resetAll();
        currentWorld = null;
    }

    static synchronized void setHidden(String name, boolean hidden, boolean nimbus) {
        for (Waypoint point : ACTIVE.values()) {
            if (point.nimbus == nimbus && point.name.equals(name)) {
                point.hidden = hidden;
                return;
            }
        }
    }

    public static synchronized void setHidden(Waypoint waypoint, boolean hidden) {
        if (ACTIVE.get(new Key(waypoint)) == waypoint) waypoint.hidden = hidden;
    }

    public static Collection<Waypoint> all() { return snapshot; }

    private static void publish() {
        if (rally != null && ACTIVE.get(new Key(rally)) != rally) rally = null;
        snapshot = Collections.unmodifiableList(new ArrayList<>(ACTIVE.values()));
    }

    private static final class Key {
        private final String name;
        private final String world;

        Key(Waypoint waypoint) {
            name = waypoint.name;
            world = waypoint.nimbus ? normalizeWorld(waypoint.world) : null;
        }

        @Override public int hashCode() {
            return 31 * name.hashCode() + Objects.hashCode(world);
        }

        @Override public boolean equals(Object other) {
            if (!(other instanceof Key)) return false;
            Key key = (Key) other;
            return name.equals(key.name) && Objects.equals(world, key.world);
        }
    }
}
