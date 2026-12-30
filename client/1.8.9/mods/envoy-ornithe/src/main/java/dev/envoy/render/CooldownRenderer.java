package dev.envoy.render;

import java.util.List;

import org.lwjgl.opengl.GL11;

import dev.envoy.EnvoyConfig;
import dev.envoy.module.cooldown.CooldownState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.entity.RenderItem;
import dev.envoy.platform.RenderGameOverlayEvent;

/**
 * Draws the cooldowns of Apollo in the HUD.
 *
 * <p>A cooldown is 42 units wide. The item is drawn at 1.4 times its size below a ring ({@code circleEnd}), which is
 * covered by an arc for the time that is left ({@code circleStart}). There are thin rings at both edges
 * ({@code circleEdge}) and a faint veil over the same share of the item. The arc starts at the top and shrinks back to
 * it, and the time ({@code textColor}) is to the right of the ring.
 *
 * <p>In their usual place, the cooldowns are at the bottom of the screen, 30 to the right of its middle and 2 above its
 * edge, with 4 between them in the configured direction. The block grows upwards. If they were moved, the position is
 * the center of the first ring and the others follow from there.
 *
 * <p>All of these are HUD units ({@link HudUnits}) instead of GUI units. {@link #begin} scales the matrix once, and
 * everything is drawn inside of it.
 */
public final class CooldownRenderer {

    private static final int TILE = 42;
    private static final int HALF = TILE / 2;
    private static final int GAP = 4;

    /**
     * How far the usual place is from the middle of the screen and from its lower edge.
     */
    private static final int REACH = 30;
    private static final int EDGE = 2;
    private static final float EDGE_OUTER = 21.0F;
    private static final float RIM = 20.0F;
    private static final float BAND_OUTER = 20.3F;
    private static final float BAND_INNER = 16.7F;
    private static final float EDGE_INNER = 17.0F;
    private static final float HOLE = 16.0F;
    private static final float ITEM_SCALE = 1.4F;

    /**
     * Where the arc starts in degrees counterclockwise from the right, which is slightly past the top.
     */
    private static final float START = 360.0F / 3.95F;
    private static final int RING_STEPS = 32;

    /**
     * The longest time text, for which a row of cooldowns has room.
     */
    private static final String WIDEST = "23h59m";
    private static final int VEIL_LIGHT = 0x33FFFFFF;
    private static final int VEIL_DARK = 0x33000000;

    public void onRenderOverlay(RenderGameOverlayEvent.Post event) {
        if (event.type != RenderGameOverlayEvent.ElementType.ALL) {
            return;
        }

        List<CooldownState.Entry> cooldowns = CooldownState.active();
        if (cooldowns.isEmpty()) {
            return;
        }

        Minecraft mc = Minecraft.getMinecraft();
        render(mc, cooldowns, units(mc));
    }

    /**
     * Returns the units of the cooldowns for the current window.
     */
    public static HudUnits units(Minecraft mc) {
        return HudUnits.of(mc.displayWidth, mc.displayHeight, new ScaledResolution(mc).getScaleFactor());
    }

    /**
     * Switch the matrix from GUI units to those of the cooldowns until {@link #end}.
     */
    public static void begin(HudUnits units) {
        GlStateManager.pushMatrix();
        if (units.ratio != 1.0F) {
            GlStateManager.scale(units.ratio, units.ratio, 1.0F);
        }
    }

    public static void end() {
        GlStateManager.popMatrix();
    }

    /**
     * Draw the cooldowns.
     *
     * <p>The matrix is in GUI units, as the game's overlay leaves it.
     */
    void render(Minecraft mc, List<CooldownState.Entry> cooldowns, HudUnits units) {
        begin(units);
        for (int i = 0; i < cooldowns.size(); i++) {
            float[] pos = ringCenter(i, cooldowns.size(), units);
            renderCooldown(mc, cooldowns.get(i), pos[0], pos[1]);
        }
        end();

        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
    }

    private static int cellWidth() {
        FontRenderer font = Minecraft.getMinecraft().fontRendererObj;
        return TILE + GAP + (font == null ? 36 : font.getStringWidth(WIDEST));
    }

    /**
     * Returns the center of a ring on this screen.
     *
     * <p>This is in the usual place until the position is moved, and otherwise counted from the configured point, which is
     * a share of the screen. The block and the point are on whole device pixels.
     */
    public static float[] ringCenter(int index, int count, HudUnits units) {
        if (!EnvoyConfig.cooldownsAnchored()) {
            return slotPosition(units.pixel(EnvoyConfig.cooldownX * units.width), units.pixel(EnvoyConfig.cooldownY * units.height), index);
        }
        EnvoyConfig.CooldownDirection direction = EnvoyConfig.cooldownDirection;
        boolean column = direction == EnvoyConfig.CooldownDirection.DOWN || direction == EnvoyConfig.CooldownDirection.UP;
        int cell = cellWidth();
        int width = column ? cell : count * cell + (count - 1) * GAP;
        int height = column ? count * TILE + (count - 1) * GAP : TILE;
        float left = units.pixel(units.width / 2.0 - width + REACH);
        float top = units.pixel(units.height - height - EDGE);
        // up and left count from the far end, so the first cooldown is the lowest or rightmost
        boolean reversed = direction == EnvoyConfig.CooldownDirection.UP || direction == EnvoyConfig.CooldownDirection.LEFT;
        int place = reversed ? count - 1 - index : index;
        return column ? new float[] {left + HALF, top + HALF + place * (TILE + GAP)} : new float[] {left + HALF + place * (cell + GAP), top + HALF};
    }

    /**
     * Returns the square of each ring as {left, top, right, bottom}, which the layout screen marks and grabs.
     */
    public static float[][] ringBounds(int count, HudUnits units) {
        float[][] bounds = new float[count][];
        for (int i = 0; i < count; i++) {
            float[] center = ringCenter(i, count, units);
            bounds[i] = new float[] {center[0] - HALF, center[1] - HALF, center[0] + HALF, center[1] + HALF};
        }
        return bounds;
    }

    /**
     * Returns the center of a ring counted from a first one at the anchor.
     *
     * <p>A row leaves room for each time text, which a column does not need.
     */
    public static float[] slotPosition(float anchorX, float anchorY, int index) {
        int across = index * (cellWidth() + GAP);
        int down = index * (TILE + GAP);
        switch (EnvoyConfig.cooldownDirection) {
            case LEFT:
                return new float[] {anchorX - across, anchorY};
            case DOWN:
                return new float[] {anchorX, anchorY + down};
            case UP:
                return new float[] {anchorX, anchorY - down};
            case RIGHT:
            default:
                return new float[] {anchorX + across, anchorY};
        }
    }

    /**
     * Draw an example for the layout screen.
     *
     * <p>Must be called between {@link #begin} and {@link #end}.
     */
    public static void renderPreview(float cx, float cy) {
        rings(cx, cy, 0.6F, 0x99595959, 0xFFE5E5E5, 0xFF404040);
        label(Minecraft.getMinecraft().fontRendererObj, "3.0s", cx, cy, 0xFFFFFFFF);
    }

    /**
     * Draw a filled rectangle, which marks the square of a ring on the layout screen.
     *
     * <p>Must be called between {@link #begin} and {@link #end}.
     */
    public static void fillRect(float left, float top, float right, float bottom, int argb) {
        paint(argb);
        GL11.glBegin(GL11.GL_TRIANGLE_STRIP);
        GL11.glVertex2f(left, top);
        GL11.glVertex2f(left, bottom);
        GL11.glVertex2f(right, top);
        GL11.glVertex2f(right, bottom);
        GL11.glEnd();
        painted();
    }

    private void renderCooldown(Minecraft mc, CooldownState.Entry entry, float cx, float cy) {
        if (entry.icon != null) {
            RenderItem renderItem = mc.getRenderItem();
            GlStateManager.pushMatrix();
            GlStateManager.translate(cx, cy, 0.0F);
            GlStateManager.scale(ITEM_SCALE, ITEM_SCALE, 1.0F);
            GlStateManager.enableRescaleNormal();
            GlStateManager.enableBlend();
            RenderHelper.enableGUIStandardItemLighting();
            renderItem.renderItemAndEffectIntoGUI(entry.icon, -8, -8);
            RenderHelper.disableStandardItemLighting();
            GlStateManager.disableRescaleNormal();
            GlStateManager.popMatrix();
        }

        long remaining = entry.remainingMillis();
        if (remaining <= 0L) {
            return;
        }
        rings(cx, cy, entry.remainingFraction(), entry.circleStartArgb, entry.circleEndArgb, entry.circleEdgeArgb);
        label(mc.fontRendererObj, formatRemaining(remaining), cx, cy, entry.textArgb);
    }

    /**
     * Draw the veil, the ring, the arc for {@code fraction} of the time and both edges in front of the item.
     */
    private static void rings(float cx, float cy, float fraction, int startArgb, int endArgb, int edgeArgb) {
        GlStateManager.pushMatrix();
        // the game draws the item far above the depth of the HUD
        GlStateManager.translate(0.0F, 0.0F, 300.0F);
        float sweep = 360.0F * fraction;
        fillSector(cx, cy, RIM, 0.0F, sweep, VEIL_LIGHT);
        fillSector(cx, cy, RIM, 0.0F, sweep, VEIL_DARK);
        fillArc(cx, cy, BAND_OUTER, BAND_INNER, 0.0F, 360.0F, RING_STEPS, endArgb);
        fillSector(cx, cy, BAND_OUTER, BAND_INNER, sweep, startArgb);
        fillArc(cx, cy, EDGE_OUTER, RIM, 0.0F, 360.0F, RING_STEPS, edgeArgb);
        fillArc(cx, cy, EDGE_INNER, HOLE, 0.0F, 360.0F, RING_STEPS, edgeArgb);
        GlStateManager.popMatrix();
    }

    /**
     * Draw the time to the right of the ring, level with its center.
     */
    private static void label(FontRenderer font, String text, float cx, float cy, int argb) {
        GlStateManager.pushMatrix();
        GlStateManager.translate(cx - EDGE_OUTER + TILE + GAP, cy - font.FONT_HEIGHT / 2.0F, 0.0F);
        font.drawStringWithShadow(text, 0, 0, argb);
        GlStateManager.popMatrix();
    }

    static String formatRemaining(long millis) {
        if (millis < 60_000L) {
            long tenths = Math.round(millis / 100.0);
            return dev.sapphire.text.T.number(tenths / 10L + "." + tenths % 10L) + "s";
        }
        long seconds = millis / 1_000L;
        long minutes = seconds / 60L % 60L;
        long hours = seconds / 3_600L % 24L;
        long days = seconds / 86_400L;
        if (days > 0L) {
            return days + "d" + hours + "h";
        }
        if (hours > 0L) {
            return hours + "h" + minutes + "m";
        }
        return minutes + "m" + seconds % 60L + "s";
    }

    /**
     * Fill the part between two radii that covers {@code sweepDeg} counterclockwise from the start.
     *
     * <p>This is drawn in pieces of one degree, where the first one begins a degree before the start so that its edge is
     * straight up.
     */
    private static void fillSector(float cx, float cy, float rOuter, float rInner, float sweepDeg, int argb) {
        // a share such as 0.6 can be slightly above its whole degree, which must not add a piece
        int pieces = (int) Math.ceil(sweepDeg - 0.001F);
        if (pieces <= 0) {
            return;
        }
        // fillArc turns clockwise, so draw the same pieces from the far end back to the start
        fillArc(cx, cy, rOuter, rInner, -(START + pieces - 1.0F), pieces, pieces, argb);
    }

    /**
     * Fill a band clockwise from {@code startDeg} (0 is right) over {@code sweepDeg} in {@code steps} straight pieces.
     */
    private static void fillArc(float cx, float cy, float rOuter, float rInner,
                                float startDeg, float sweepDeg, int steps, int argb) {
        if (sweepDeg <= 0.0F) {
            return;
        }
        paint(argb);

        GL11.glBegin(GL11.GL_TRIANGLE_STRIP);
        for (int i = 0; i <= steps; i++) {
            double angle = Math.toRadians(startDeg + sweepDeg * (i / (double) steps));
            float cos = (float) Math.cos(angle);
            float sin = (float) Math.sin(angle);
            GL11.glVertex2f(cx + cos * rOuter, cy + sin * rOuter);
            GL11.glVertex2f(cx + cos * rInner, cy + sin * rInner);
        }
        GL11.glEnd();

        painted();
    }

    /**
     * Starts plain blended shapes in the given color, until {@link #painted}.
     *
     * <p>A color without an alpha is solid.
     */
    private static void paint(int argb) {
        int alpha = (argb >>> 24) & 0xFF;
        float a = alpha == 0 ? 1.0F : alpha / 255.0F;
        float r = ((argb >> 16) & 0xFF) / 255.0F;
        float g = ((argb >> 8) & 0xFF) / 255.0F;
        float b = (argb & 0xFF) / 255.0F;

        GlStateManager.disableTexture2D();
        GlStateManager.enableBlend();
        GlStateManager.disableAlpha();
        GlStateManager.color(r, g, b, a);
    }

    private static void painted() {
        GlStateManager.enableAlpha();
        GlStateManager.enableTexture2D();
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
    }
}
