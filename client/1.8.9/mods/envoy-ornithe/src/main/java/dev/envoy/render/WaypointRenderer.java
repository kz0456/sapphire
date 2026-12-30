package dev.envoy.render;

import dev.sapphire.text.T;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import org.lwjgl.opengl.GL11;

import dev.envoy.module.waypoint.VesperMarkers;
import dev.envoy.module.waypoint.WaypointState;
import dev.envoy.module.waypoint.WaypointController;
import dev.envoy.module.waypoint.LocalWaypoints;
import dev.envoy.EnvoySettings;
import dev.sapphire.replay.ReplayState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.entity.Entity;
import net.minecraft.util.Vec3;
import dev.envoy.platform.RenderWorldLastEvent;

/**
 * Projects local and server waypoints for the compact overlay or the classic label and beam renderer.
 */
public final class WaypointRenderer {

    private static final float BEAM_HALF_WIDTH = 0.15F;
    private static final float BEAM_HEIGHT = 300.0F;
    private static final float EDGE_MARGIN = 16.0F;
    private static final float TEXT_SCALE = 0.75F;
    private static final float DIST_SCALE = 0.8F;

    private final MarkerOverlay compact = new MarkerOverlay();

    public void onRenderWorld(RenderWorldLastEvent event) {
        if (!WaypointController.visible() || (WaypointState.all().isEmpty() && VesperMarkers.isEmpty() && !LocalWaypoints.hasCurrent())) {
            compact.reset();
            return;
        }

        Minecraft mc = Minecraft.getMinecraft();
        Entity viewer = mc.getRenderViewEntity();
        if (viewer == null) {
            return;
        }

        RenderManager renderManager = mc.getRenderManager();

        Vec3 camera = new Vec3(renderManager.viewerPosX, renderManager.viewerPosY, renderManager.viewerPosZ);
        ScaledResolution resolution = new ScaledResolution(mc);

        // the interpolated camera of this frame, not the entity's last tick position
        double vx = viewer.lastTickPosX + (viewer.posX - viewer.lastTickPosX) * event.partialTicks;
        double vy = viewer.lastTickPosY + (viewer.posY - viewer.lastTickPosY) * event.partialTicks + viewer.getEyeHeight();
        double vz = viewer.lastTickPosZ + (viewer.posZ - viewer.lastTickPosZ) * event.partialTicks;
        Vec3 gaze = viewer.getLook(event.partialTicks);
        double lookSign = mc.gameSettings.thirdPersonView == 2 ? -1 : 1;

        boolean minimal = EnvoySettings.compactWaypoints;
        if (!minimal) compact.reset();
        else if (mc.thePlayer != null && viewer == mc.thePlayer) {
            // must use the same origin as the five-block arrival check
            vy = dev.envoy.platform.WaypointPlatform.feetY(mc)
                + (viewer.lastTickPosY - viewer.posY) * (1 - event.partialTicks);
        }
        List<ScreenTag> labels = minimal ? Collections.emptyList() : new ArrayList<>();
        List<WaypointState.Waypoint> displayed = new ArrayList<WaypointState.Waypoint>(EnvoySettings.waypointShowServer || ReplayState.active ? WaypointState.all() : java.util.Collections.<WaypointState.Waypoint>emptyList());
        if (EnvoySettings.waypointShowServer) VesperMarkers.appendTo(displayed);
        displayed.addAll(LocalWaypoints.currentMarkers());
        for (WaypointState.Waypoint waypoint : displayed) {
            if (waypoint.hidden || !WaypointState.inCurrentWorld(waypoint)) {
                continue;
            }
            double cx = waypoint.x + 0.5D - camera.xCoord;
            double cy = waypoint.y - camera.yCoord;
            double markerY = waypoint.markerY - camera.yCoord;
            double cz = waypoint.z + 0.5D - camera.zCoord;
            double dx = waypoint.x + 0.5D - vx;
            double dy = (waypoint.isServerRally() ? waypoint.markerY : waypoint.y + 0.5D) - vy;
            double dz = waypoint.z + 0.5D - vz;
            double exactDistance = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (EnvoySettings.waypointMaxDistance > 0 && exactDistance > EnvoySettings.waypointMaxDistance) continue;

            if (minimal) {
                compact.add(waypoint, cx, markerY, cz, exactDistance, resolution);
                continue;
            }
            boolean nimbus = waypoint.usesNimbusRules();
            if (waypoint.showBeam && (nimbus || EnvoySettings.waypointBeam)) {
                waypoint.seen = true;
                renderBeam(cx, cy, cz, waypoint.colorArgb, exactDistance);
            }
            WaypointState.Style style = waypoint.style;
            if (nimbus && !waypoint.showText) continue;
            boolean serverStyle = nimbus && style != null;
            boolean lookingNear = serverStyle ? style.onlyLookingNear
                : EnvoySettings.waypointOnlyLookingNear || style != null && style.onlyLookingNear;
            if (lookingNear) {
                double dot = (gaze.xCoord * dx + gaze.yCoord * dy + gaze.zCoord * dz) * lookSign;
                if (dot < exactDistance * 0.98D) continue;
            }
            boolean drawName = (nimbus || EnvoySettings.waypointName) && waypoint.showText && !waypoint.name.isEmpty();
            boolean drawDistance = (nimbus || EnvoySettings.waypointDistance) && waypoint.showDistance;
            boolean drawIcon = serverStyle ? style.showIcon : EnvoySettings.waypointMarker && (style == null || style.showIcon);
            if (!drawName && !drawDistance && !drawIcon) {
                continue;
            }
            if (drawIcon) CompassMarkers.waypoint(dx, dz, waypoint.colorArgb);
            double[] screen = Projection.marker(cx, markerY, cz, resolution);
            if (screen != null && screen[0] >= 0.0D && screen[0] <= resolution.getScaledWidth()
                && screen[1] >= 0.0D && screen[1] <= resolution.getScaledHeight()) {
                waypoint.seen = true;
                labels.add(new ScreenTag(screen[0], screen[1], waypoint, (int) Math.round(exactDistance),
                    drawName, drawDistance, drawIcon));
            }
        }

        if (minimal) {
            compact.render(resolution, mc.fontRendererObj);
            return;
        }
        if (labels.isEmpty()) {
            return;
        }

        int screenWidth = resolution.getScaledWidth();
        int screenHeight = resolution.getScaledHeight();
        FontRenderer font = mc.fontRendererObj;

        for (ScreenTag label : labels) {
            label.measure(font, screenWidth - EDGE_MARGIN * 2.0F);
            double halfW = label.width / 2.0D;
            label.x = Math.max(EDGE_MARGIN + halfW, Math.min(screenWidth - EDGE_MARGIN - halfW, label.x));
            label.y = Math.max(EDGE_MARGIN + label.height, Math.min(screenHeight - EDGE_MARGIN - 6.0D, label.y));
        }
        Collections.sort(labels, new Comparator<ScreenTag>() {
            public int compare(ScreenTag a, ScreenTag b) {
                return Double.compare(a.y, b.y);
            }
        });
        for (int i = 0; i < labels.size(); i++) {
            ScreenTag cur = labels.get(i);
            for (int pass = 0; pass < 4; pass++) {
                boolean moved = false;
                for (int j = 0; j < i; j++) {
                    ScreenTag other = labels.get(j);
                    if (Math.abs(cur.x - other.x) < (cur.width + other.width) / 2.0D + 2.0D
                        && cur.y - cur.height < other.y + 6.0D && cur.y + 6.0D > other.y - other.height) {
                        cur.y = Math.min(screenHeight - EDGE_MARGIN, other.y + 6.0D + cur.height + 2.0D);
                        moved = true;
                    }
                }
                if (!moved) break;
            }
        }
        setupOverlay(resolution);
        try {
            for (ScreenTag label : labels) label.paint(font);
        } finally {
            cleanupOverlay();
        }
    }

    private static float positive(float value, float fallback, float min, float max) {
        float selected = Float.isFinite(value) && value > 0 ? value : fallback;
        return Math.max(min, Math.min(max, selected));
    }

    /**
     * The text box and marker of one waypoint.
     *
     * <p>Positioned in scaled screen coordinates below a pixel, so that it moves smoothly.
     */
    private static final class ScreenTag {
        double x;
        double y;
        final WaypointState.Waypoint waypoint;
        final int distance;
        final boolean drawName;
        final boolean drawDistance;
        final boolean drawIcon;
        final boolean border;
        final boolean shadow;
        final float scale;
        final float markerScale;
        final float padding;
        float nameWidth;
        float distWidth;
        double width;
        double height;
        String distText;
        String nameText;

        ScreenTag(double x, double y, WaypointState.Waypoint waypoint, int distance,
              boolean drawName, boolean drawDistance, boolean drawIcon) {
            this.x = x;
            this.y = y;
            this.waypoint = waypoint;
            this.distance = distance;
            this.drawName = drawName;
            this.drawDistance = drawDistance;
            this.drawIcon = drawIcon;
            WaypointState.Style style = waypoint.style;
            boolean serverStyle = waypoint.usesNimbusRules() && style != null;
            border = serverStyle ? style.boxBorder : EnvoySettings.waypointLabelBorder && (style == null || style.boxBorder);
            shadow = style == null ? EnvoySettings.waypointTextShadow : style.textShadow;
            scale = positive(style == null ? 0 : style.labelScale, EnvoySettings.waypointTextScale, 0.1F, 3.0F) * TEXT_SCALE;
            markerScale = positive(style == null ? 0 : style.iconScale, EnvoySettings.waypointMarkerScale, 0.1F, 3.0F);
            padding = (serverStyle && style.padding == 0.0F ? 0.0F
                : positive(style == null ? 0 : style.padding, EnvoySettings.waypointLabelPadding, 1, 8)) * 0.5F;
        }

        void measure(FontRenderer font, float availableWidth) {
            if (!drawName && !drawDistance) {
                width = height = 4 * markerScale;
                return;
            }
            distText = distance >= 1000 ? T.number(String.format(java.util.Locale.ROOT, "%.1fkm", distance / 1000.0D)) : distance + "m";
            nameText = drawName ? font.trimStringToWidth(LocalWaypoints.shown(waypoint.name), Math.max(0, (int) ((availableWidth - 2 * padding) / scale))) : "";
            nameWidth = font.getStringWidth(nameText) * scale;
            distWidth = drawDistance ? font.getStringWidth(distText) * scale * DIST_SCALE : 0.0F;
            width = Math.max(nameWidth, distWidth) + padding * 2.0D;
            height = (drawName ? 9.0D * scale : 0.0D) + (drawDistance ? 9.0D * scale * DIST_SCALE : 0.0D) + padding * 2.0D;
        }

        void paint(FontRenderer font) {
            int rgb = waypoint.colorArgb & 0xFFFFFF;
            if (drawIcon) diamond(x, y, 2.0D * markerScale, 0xFF000000 | rgb);
            if (!drawName && !drawDistance) return;
            double left = x - width / 2.0D;
            double top = y - height - 4.0D;
            if (EnvoySettings.waypointLabelBackground) {
                fillRect(left, top, left + width, top + height, ((int) (EnvoySettings.waypointLabelBackgroundOpacity * 255.0F) & 0xFF) << 24);
            }
            if (border) fillRect(left, top + height - 1.0D, left + width, top + height, 0xFF000000 | rgb);
            double ty = top + padding;
            if (drawName) {
                text(font, nameText, x - nameWidth / 2.0D, ty, scale, 0xFF000000 | rgb);
                ty += 9.0D * scale;
            }
            if (drawDistance) {
                text(font, distText, x - distWidth / 2.0D, ty, scale * DIST_SCALE, 0xFFE0E0E0);
            }
        }

        private void text(FontRenderer font, String text, double tx, double ty, float scale, int color) {
            GlStateManager.pushMatrix();
            GlStateManager.translate((float) tx, (float) ty, 0.0F);
            GlStateManager.scale(scale, scale, 1.0F);
            font.drawString(text, 0, 0, color, shadow);
            GlStateManager.popMatrix();
        }
    }

    static void fillRect(double x1, double y1, double x2, double y2, int argb) {
        quad(x1, y1, x2, y1, x2, y2, x1, y2, argb);
    }

    private static void diamond(double cx, double cy, double r, int argb) {
        quad(cx, cy - r, cx + r, cy, cx, cy + r, cx - r, cy, argb);
    }

    private static void quad(double x1, double y1, double x2, double y2, double x3, double y3, double x4, double y4, int argb) {
        float a = ((argb >> 24) & 0xFF) / 255.0F;
        float r = ((argb >> 16) & 0xFF) / 255.0F;
        float g = ((argb >> 8) & 0xFF) / 255.0F;
        float b = (argb & 0xFF) / 255.0F;
        GlStateManager.disableTexture2D();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
        Tessellator tessellator = Tessellator.getInstance();
        WorldRenderer wr = tessellator.getWorldRenderer();
        wr.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
        wr.pos(x1, y1, 0.0D).color(r, g, b, a).endVertex();
        wr.pos(x4, y4, 0.0D).color(r, g, b, a).endVertex();
        wr.pos(x3, y3, 0.0D).color(r, g, b, a).endVertex();
        wr.pos(x2, y2, 0.0D).color(r, g, b, a).endVertex();
        tessellator.draw();
        GlStateManager.disableBlend();
        GlStateManager.enableTexture2D();
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
    }

    private static void beamVertex(double x, double y, double z, float r, float g, float b, float a) {
        GL11.glColor4f(r, g, b, a);
        GL11.glVertex3d(x, y, z);
    }

    private static void renderBeam(double rx, double ry, double rz, int argb, double distance) {
        float r = ((argb >> 16) & 0xFF) / 255.0F;
        float g = ((argb >> 8) & 0xFF) / 255.0F;
        float b = (argb & 0xFF) / 255.0F;
        float alpha = Math.max(0.0F, Math.min(1.0F, EnvoySettings.waypointBeamOpacity));
        // fades out when approached, and gets wider with distance to stay visible
        alpha *= (float) Math.max(0.0D, Math.min(1.0D, (distance - 2.0D) / 10.0D));
        if (alpha <= 0.0F) {
            return;
        }
        float half = (float) Math.min(1.2D, Math.max(BEAM_HALF_WIDTH, distance * 0.002D)) * EnvoySettings.waypointBeamWidth;

        GlStateManager.pushMatrix();
        GlStateManager.translate(rx, ry, rz);
        GlStateManager.disableTexture2D();
        GlStateManager.disableLighting();
        GlStateManager.disableCull();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, 1, 0);
        GlStateManager.depthMask(false);
        GlStateManager.disableDepth();

        // a flat shade model left by another pass would turn the fade into one color
        GlStateManager.shadeModel(GL11.GL_SMOOTH);
        GL11.glBegin(GL11.GL_QUADS);
        beamVertex(-half, 0.0D, 0.0D, r, g, b, alpha);
        beamVertex(half, 0.0D, 0.0D, r, g, b, alpha);
        beamVertex(half, BEAM_HEIGHT, 0.0D, r, g, b, 0.0F);
        beamVertex(-half, BEAM_HEIGHT, 0.0D, r, g, b, 0.0F);
        beamVertex(0.0D, 0.0D, -half, r, g, b, alpha);
        beamVertex(0.0D, 0.0D, half, r, g, b, alpha);
        beamVertex(0.0D, BEAM_HEIGHT, half, r, g, b, 0.0F);
        beamVertex(0.0D, BEAM_HEIGHT, -half, r, g, b, 0.0F);
        GL11.glEnd();
        // the last vertex left the current color transparent while GlStateManager still believes it is white,
        // which would make its color(1, 1, 1, 1) below do nothing
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);

        GlStateManager.enableDepth();
        GlStateManager.depthMask(true);
        GlStateManager.enableCull();
        GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
        GlStateManager.disableBlend();
        GlStateManager.enableTexture2D();
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        GlStateManager.popMatrix();
    }

    static void beginShapes() {
        GlStateManager.disableTexture2D();
        GlStateManager.disableCull();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        GlStateManager.alphaFunc(GL11.GL_GREATER, 0);
        GL11.glBegin(GL11.GL_QUADS);
    }

    static void endShapes() {
        GL11.glEnd();
        GL11.glColor4f(1, 1, 1, 1);
        GlStateManager.color(1, 1, 1, 1);
        GlStateManager.alphaFunc(GL11.GL_GREATER, 0.1F);
        GlStateManager.disableBlend();
        GlStateManager.enableCull();
        GlStateManager.enableTexture2D();
    }

    static void text(FontRenderer font, String value, float x, float y, float scale, int color) {
        if (value.isEmpty() || (color >>> 24) < 4) return;
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        GlStateManager.alphaFunc(GL11.GL_GREATER, 0);
        GlStateManager.pushMatrix();
        try {
            GlStateManager.translate(x, y, 0F);
            GlStateManager.scale(scale, scale, 1F);
            font.drawString(value, 0, 0, color, EnvoySettings.waypointTextShadow);
        } finally {
            GlStateManager.popMatrix();
            GlStateManager.alphaFunc(GL11.GL_GREATER, 0.1F);
            GlStateManager.disableBlend();
        }
    }

    static void setupOverlay(ScaledResolution resolution) {
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glPushMatrix();
        GL11.glLoadIdentity();
        GL11.glOrtho(0.0D, resolution.getScaledWidth(), resolution.getScaledHeight(), 0.0D, -1.0D, 1.0D);
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glPushMatrix();
        GL11.glLoadIdentity();

        GlStateManager.disableDepth();
        GlStateManager.disableLighting();
    }

    static void cleanupOverlay() {
        GlStateManager.enableDepth();
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);

        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glPopMatrix();
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glPopMatrix();
    }
}
