package dev.envoy.render;

import dev.envoy.module.waypoint.LocalWaypoints;
import dev.envoy.EnvoySettings;
import dev.sapphire.replay.ReplayState;
import dev.envoy.module.waypoint.WaypointState.Waypoint;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.ScaledResolution;
import org.lwjgl.opengl.GL11;
import java.util.ArrayList;
import java.util.List;

/**
 * The markers in screen space, shared by both versions.
 *
 * <p>Only the one closest to the crosshair gets a label.
 */
final class MarkerOverlay {
    private static final int MAX_ALPHA = 127;
    private final List<Pin> pins = new ArrayList<>();
    private Waypoint focused;
    private long previousFrame;
    private float reveal;

    private static final class Pin {
        final Waypoint point;
        final double x, y, distance;
        final int alpha;

        Pin(Waypoint point, double[] screen, double distance, int alpha) {
            this.point = point;
            this.x = screen[0];
            this.y = screen[1];
            this.distance = distance;
            this.alpha = alpha;
        }
    }

    static int waypointAlpha(double distance) {
        return (int) (MAX_ALPHA * Math.max(0, Math.min(1, (distance - 5) / 20)));
    }

    static int teamColor(int argb, double distance) {
        int source = argb >>> 24;
        int peak = source == 0 ? MAX_ALPHA : Math.min(MAX_ALPHA, source);
        int alpha = (int) (peak * Math.max(0, Math.min(1, (distance - 2) / 6)));
        return alpha << 24 | (argb & 0xFFFFFF);
    }

    void reset() {
        pins.clear();
        focused = null;
        previousFrame = 0;
        reveal = 0;
    }

    void add(Waypoint point, double x, double y, double z, double distance, ScaledResolution screen) {
        int source = point.colorArgb >>> 24;
        int alpha = Math.min(waypointAlpha(distance), source == 0 ? MAX_ALPHA : source);
        if (alpha == 0) return;
        CompassMarkers.waypoint(x, z, alpha << 24 | (point.colorArgb & 0xFFFFFF));
        double[] pos = Projection.marker(x, y, z, screen);
        if (pos != null && pos[0] >= 0 && pos[0] <= screen.getScaledWidth()
                && pos[1] >= 0 && pos[1] <= screen.getScaledHeight()) {
            point.seen = true;
            pins.add(new Pin(point, pos, distance, alpha));
        }
    }

    void render(ScaledResolution screen, FontRenderer font) {
        if (pins.isEmpty()) {
            reset();
            return;
        }
        try {
            Pin label = select(screen.getScaledWidth(), screen.getScaledHeight(), ReplayState.nanos());
            WaypointRenderer.setupOverlay(screen);
            try {
                WaypointRenderer.beginShapes();
                try {
                    for (Pin pin : pins) diamond(pin);
                } finally {
                    WaypointRenderer.endShapes();
                }
                if (label != null) drawLabel(font, label, screen.getScaledWidth(), screen.getScaledHeight());
            } finally {
                WaypointRenderer.cleanupOverlay();
            }
        } finally {
            pins.clear();
        }
    }

    private Pin select(int width, int height, long now) {
        double radius = Math.max(6, height * 0.045);
        double best = radius * radius;
        Pin target = null, old = null;
        for (Pin pin : pins) {
            if (pin.point == focused) old = pin;
            if (!pin.point.showText || !(EnvoySettings.waypointName && !pin.point.name.isEmpty()
                    || EnvoySettings.waypointDistance && pin.point.showDistance)) continue;
            double dx = pin.x - width * 0.5, dy = pin.y - height * 0.5;
            double score = dx * dx + dy * dy;
            if (score < best || (score == best && target != null && pin.distance < target.distance)) {
                target = pin;
                best = score;
            }
        }
        float step = previousFrame == 0 ? 0 : (now - previousFrame) / 120000000F;
        previousFrame = now;
        if (target == null) {
            reveal = old == null ? 0 : Math.max(0, reveal - step);
            if (reveal == 0) focused = null;
            return reveal > 0 ? old : null;
        }
        if (target.point != focused) { reveal = 0; step = 0; }
        focused = target.point;
        reveal = Math.min(1, reveal + step);
        return target;
    }

    private void drawLabel(FontRenderer font, Pin pin, int width, int height) {
        int alpha = (int) (pin.alpha * reveal);
        // vanilla treats alpha values from 0 to 3 as fully opaque
        if (alpha < 4) return;
        float scale = Math.max(0.5F, Math.min(0.75F, EnvoySettings.waypointTextScale * 0.625F));
        String distance = EnvoySettings.waypointDistance && pin.point.showDistance
            ? Math.round(pin.distance) + "m" : "";
        String name = EnvoySettings.waypointName ? LocalWaypoints.shown(pin.point.name) : "";
        name = font.trimStringToWidth(name, Math.max(0, Math.min(80, width / 4) - font.getStringWidth(distance) - 6));
        int nameWidth = font.getStringWidth(name);
        int gap = nameWidth > 0 && !distance.isEmpty() ? 5 : 0;
        float total = (nameWidth + gap + font.getStringWidth(distance)) * scale;
        float left = Math.max(3, Math.min((float) pin.x - total / 2, width - total - 3));
        // keep the crosshair clear as the diamond passes below the center of the view
        float top = Math.min((float) pin.y, height * 0.5F) - 8 - font.FONT_HEIGHT * scale;
        if (top < 2) top = (float) pin.y + 7;
        if (EnvoySettings.waypointLabelBackground) {
            int shade = (int) (alpha * Math.min(1F, EnvoySettings.waypointLabelBackgroundOpacity));
            WaypointRenderer.fillRect(left - 2, top - 1, left + total + 2, top + font.FONT_HEIGHT * scale + 1, shade << 24);
        }
        int ink = alpha << 24;
        WaypointRenderer.text(font, name, left, top, scale, ink | (pin.point.colorArgb & 0xFFFFFF));
        WaypointRenderer.text(font, distance, left + (nameWidth + gap) * scale, top, scale, ink | 0xFFFFFF);
    }

    private static void color(int rgb, int alpha) {
        GL11.glColor4f(((rgb >> 16) & 255) / 255F, ((rgb >> 8) & 255) / 255F, (rgb & 255) / 255F, alpha / 255F);
    }

    private static void diamond(Pin pin) {
        double radius = Math.max(2.0, Math.min(4.5, EnvoySettings.waypointMarkerScale * 2.5));
        double inner = radius * 0.57;
        color(pin.point.colorArgb, pin.alpha);
        for (int i = 0; i < 4; i++) {
            int dx = i == 0 ? 1 : i == 2 ? -1 : 0;
            int dy = i == 1 ? 1 : i == 3 ? -1 : 0;
            GL11.glVertex2d(pin.x + dx * radius, pin.y + dy * radius);
            GL11.glVertex2d(pin.x - dy * radius, pin.y + dx * radius);
            GL11.glVertex2d(pin.x - dy * inner, pin.y + dx * inner);
            GL11.glVertex2d(pin.x + dx * inner, pin.y + dy * inner);
        }
    }

    static void chevron(double x, double y, int argb) {
        color(argb, argb >>> 24);
        for (int sign = -1; sign <= 1; sign += 2) {
            GL11.glVertex2d(x + sign * 2.5, y - 3.8);
            GL11.glVertex2d(x, y - 1.5);
            GL11.glVertex2d(x, y);
            GL11.glVertex2d(x + sign * 2.5, y - 2.3);
        }
    }
}
