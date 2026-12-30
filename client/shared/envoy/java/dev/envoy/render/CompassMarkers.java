package dev.envoy.render;

import java.util.Arrays;
import java.util.function.LongConsumer;

/**
 * The directions of the markers, taken from the same frame and checks as those in the world.
 */
public final class CompassMarkers {
    private static final Bearings team = new Bearings();
    private static final Bearings waypoints = new Bearings();

    private CompassMarkers() {}

    public static void newFrame() {
        team.size = 0;
        waypoints.size = 0;
    }

    public static void teammate(double dx, double dz, int color) {
        team.add(dx, dz, color);
    }

    public static void waypoint(double dx, double dz, int color) {
        waypoints.add(dx, dz, color);
    }

    public static boolean hasMarkers(boolean teammates) {
        return (teammates ? team : waypoints).size > 0;
    }

    public static void visit(boolean teammates, LongConsumer consumer) {
        Bearings marks = teammates ? team : waypoints;
        for (int i = 0; i < marks.size; i++) consumer.accept(marks.values[i]);
    }

    private static final class Bearings {
        long[] values = new long[8];
        int size;

        void add(double dx, double dz, int color) {
            if (dx == 0 && dz == 0) return;
            if (size == values.length) values = Arrays.copyOf(values, size * 2);
            float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
            values[size++] = ((long) Float.floatToRawIntBits(yaw) << 32) | (color & 0xffffffffL);
        }
    }
}
