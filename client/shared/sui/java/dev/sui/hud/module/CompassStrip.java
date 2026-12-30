package dev.sui.hud.module;

import dev.sapphire.text.T;
import dev.sui.Sui;
import dev.sui.font.SapphireFontRenderer;
import dev.sui.hud.AbstractHudModule;
import dev.sui.hud.HudManager;
import dev.sui.hud.HudSpace;
import dev.sui.hud.LayoutMath;
import dev.sui.hud.Anchor;
import dev.sui.hud.Setting;
import dev.sui.render.Draw;
import dev.sui.sapphire.Gfx;
import java.lang.reflect.Method;
import java.util.function.LongConsumer;
import net.minecraft.util.MathHelper;

/**
 * A horizontal compass that moves with the camera.
 *
 * <p>Zero degrees is south in Minecraft.
 */
abstract class CompassStrip extends AbstractHudModule {
  private static final String[] CARDINALS = {"S", "SW", "W", "NW", "N", "NE", "E", "SE"};
  private static final String[] DEGREES = new String[360];
  private static final float PIXELS_PER_DEGREE = 748f / 360f;
  private static final int STRIP_HEIGHT = 29, MARKER_ROW = 7;

  static {
    for (int i = 0; i < DEGREES.length; i++) DEGREES[i] = Integer.toString(i);
  }

  private final Setting.Slider width = grouped("Display", add(new Setting.Slider("Compass width", 280, 168, 448, 1, "Width of the compass strip")));
  private final Setting.Toggle marker = grouped("Display", add(new Setting.Toggle("Show marker", true, "Mark the center of the compass")));
  private final Setting.Toggle value = grouped("Display", add(new Setting.Toggle("Show degrees", true, "Show the camera heading in degrees")));
  private final Setting.Toggle withTab = grouped("Display", adv(new Setting.Toggle("Show with player list", false, "Keep the compass visible while the player list is open")));

  protected CompassStrip() {
    super("Direction", false, Anchor.TOP_CENTER, 0, 0, 280, STRIP_HEIGHT);
    background.makeDefault(false);
    textShadow.makeDefault(false);
  }

  private AbstractHudModule coordinates, sprint;
  private BossBarModule boss;

  @Override public LayoutMath.Box box(HudSpace space) {
    LayoutMath.Box strip = super.box(space);
    HudManager hud = Sui.hud();
    if (hud == null || strip.anchor != Anchor.TOP_CENTER || strip.offsetX != 0 || strip.offsetY != 0) return strip;
    if (coordinates == null) {
      coordinates = hud.find("Coordinates");
      sprint = hud.find("Toggle sprint");
      boss = (BossBarModule) hud.find("Boss bar");
    }
    boolean preview = hud.editorOpen();
    if (boss != null && boss.enabled() && (preview || boss.shownOnHud() && boss.live())
        && boss.anchor() == Anchor.TOP_CENTER && boss.offsetX() == 0 && boss.offsetY() == 1) {
      LayoutMath.Box bar = boss.box(space);
      float bottom = bar.y() + bar.h();
      if (strip.y() < bottom && strip.y() + strip.h() > bar.y() && bottom + 3 + strip.h() <= space.height)
        strip.offsetY = bottom + 3 - strip.y();
    }
    // crop both ends by the same amount. the spacing of the ticks, settings and custom positions stay intact
    float room = (float) space.width / 2;
    room = cornerRoom(coordinates, Anchor.TOP_LEFT, space, strip, room, preview);
    room = cornerRoom(sprint, Anchor.TOP_RIGHT, space, strip, room, preview);
    if (room * 2 < strip.w()) strip.width = Math.min(strip.width, Math.max(24, (float) Math.floor(room * 2 / strip.scale)));
    return strip;
  }

  private static float cornerRoom(AbstractHudModule corner, Anchor anchor, HudSpace space, LayoutMath.Box strip, float room, boolean preview) {
    if (corner == null || !corner.drawn() || (!preview && !corner.shownOnHud()) || corner.width() <= 0
        || corner.anchor() != anchor || corner.offsetX() != 0 || corner.offsetY() != 0) return room;
    LayoutMath.Box other = corner.box(space);
    if (strip.y() >= other.y() + other.h() || strip.y() + strip.h() <= other.y()) return room;
    float half = (float) space.width / 2;
    float edge = anchor == Anchor.TOP_LEFT ? half - other.x() - other.w() : other.x() - half;
    return Math.min(room, edge - 6);
  }

  @Override protected boolean padded() { return false; }
  private final Setting.Choice team = placement("Teammate markers");
  private final Setting.Choice waypoint = placement("Waypoint markers");
  private final LongConsumer drawMark = this::mark;
  private static final Method visit = markerMethod("visit", boolean.class, LongConsumer.class);
  private static final Method hasMarkers = markerMethod("hasMarkers", boolean.class);
  private boolean above;
  private float markerHeading, markerY;
  private boolean teamShape;

  private Setting.Choice placement(String name) {
    return grouped("Display", add(new Setting.Choice(name, "Above", "Above", "Below", "Off")));
  }

  @Override public void tick() {
    boolean teammates = !"Off".equals(team.get()) && hasMarkers(true);
    boolean waypoints = !"Off".equals(waypoint.get()) && hasMarkers(false);
    above = teammates && "Above".equals(team.get()) || waypoints && "Above".equals(waypoint.get());
    boolean below = teammates && "Below".equals(team.get()) || waypoints && "Below".equals(waypoint.get());
    // keep the empty strip at its native height. a visible row of markers needs room even at the edge of the screen
    size(width.get(), STRIP_HEIGHT + (above ? MARKER_ROW : 0) + (below ? MARKER_ROW : 0));
  }

  @Override protected boolean nothingToShow() { return !withTab.get() && playerListOpen(); }
  protected abstract boolean playerListOpen();
  protected abstract net.minecraft.entity.Entity camera();

  static float heading(float yaw) {
    float angle = yaw - MathHelper.floor_float(yaw / 360f) * 360f;
    return angle >= 0 && angle < 360 ? angle : 0f;
  }

  @Override protected void draw(float partialTicks, boolean editor) {
    net.minecraft.entity.Entity camera = camera();
    if (camera == null) camera = mc.thePlayer;
    float top = above ? MARKER_ROW : 0f;
    // moving the mouse already updates the camera between game ticks
    float yaw = editor || camera == null ? 180f : camera.rotationYaw;
    float heading = heading(yaw);
    float mid = contentWidth() / 2f;
    int color = textColor.get();
    int nearest = (int) Math.floor(heading / 5f);
    int count = (int) Math.ceil(mid / (5f * PIXELS_PER_DEGREE));
    int first = nearest - count, last = nearest + count + 1;
    Gfx.beginColor();
    try {
      drawTicks(first, last, heading, mid, top, color);
      if (!editor && camera != null && mc.theWorld != null && visit != null) {
        markerHeading = heading;
        renderMarks(team.get(), true, top);
        renderMarks(waypoint.get(), false, top);
      }
    } finally {
      Gfx.endColor();
    }
    for (int tick = first + Math.floorMod(-first, 9); tick <= last; tick += 9) {
      float x = mid + (tick * 5f - heading) * PIXELS_PER_DEGREE;
      float edge = Math.min(x, contentWidth() - x);
      String direction = T.in("compass", CARDINALS[Math.floorMod(tick / 9, 8)]);
      int labelWidth = textWidth(direction);
      if (edge < labelWidth / 2f) continue;
      int tint = (color & 0xFFFFFF) | Math.round((color >>> 24) * Math.min(1f, edge / (mid / 2))) << 24;
      text(direction, x - labelWidth / 2f, top + 1, tint);
    }
    if (marker.get()) {
      Draw.rect(mid - .5f, top + 16f, mid + .5f, top + 17f, color);
      Draw.rect(mid - 1.5f, top + 17f, mid + 1.5f, top + 18f, color);
      Draw.rect(mid - 2.5f, top + 18f, mid + 2.5f, top + 19f, color);
    }
    if (value.get()) centered(DEGREES[(int) heading], top + 20f);
  }

  private void drawTicks(int first, int last, float heading, float mid, float top, int color) {
    for (int tick = first; tick <= last; tick++) {
      float x = mid + (tick * 5f - heading) * PIXELS_PER_DEGREE;
      float edge = Math.min(x, contentWidth() - x);
      if (edge < 1) continue;
      float end = top + (tick % 9 == 0 ? 16 : tick % 3 == 0 ? 14 : 13);
      movingRect(x - 1, top + 11, x + 1, end, color, Math.min(1f, edge / (mid / 2)));
    }
  }

  /**
   * Draw a rectangle with moving edges that fade across one physical pixel, with a solid center.
   */
  private static void movingRect(float left, float top, float right, float bottom, int color, float opacity) {
    float halfPixel = .5f / Math.max(.5f, SapphireFontRenderer.hudPixels);
    float r = (color >> 16 & 255) / 255f, g = (color >> 8 & 255) / 255f, b = (color & 255) / 255f;
    float a = (color >>> 24) / 255f * opacity;
    band(left - halfPixel, left + halfPixel, top, bottom, r, g, b, 0, a);
    band(left + halfPixel, right - halfPixel, top, bottom, r, g, b, a, a);
    band(right - halfPixel, right + halfPixel, top, bottom, r, g, b, a, 0);
  }

  private static void band(float left, float right, float top, float bottom, float r, float g, float b, float a0, float a1) {
    Gfx.vertex(left, top, r, g, b, a0);
    Gfx.vertex(left, bottom, r, g, b, a0);
    Gfx.vertex(right, bottom, r, g, b, a1);
    Gfx.vertex(right, top, r, g, b, a1);
  }

  private static Method markerMethod(String name, Class<?>... parameters) {
    try {
      return Class.forName("dev.envoy.render.CompassMarkers").getMethod(name, parameters);
    } catch (ReflectiveOperationException | LinkageError unavailable) {
      return null;
    }
  }

  private boolean hasMarkers(boolean teammates) {
    if (mc.theWorld == null || hasMarkers == null) return false;
    try {
      return (Boolean) hasMarkers.invoke(null, teammates);
    } catch (ReflectiveOperationException unavailable) {
      return false;
    }
  }

  private void renderMarks(String placement, boolean teammate, float top) {
    if ("Off".equals(placement)) return;
    teamShape = teammate;
    markerY = "Above".equals(placement) ? 3f : top + 32f;
    try {
      visit.invoke(null, teammate, drawMark);
    } catch (ReflectiveOperationException ignored) {}
  }

  private void mark(long packed) {
    float bearing = Float.intBitsToFloat((int) (packed >>> 32));
    float delta = MathHelper.wrapAngleTo180_float(bearing - markerHeading);
    float x = Math.max(2f, Math.min(contentWidth() - 2f, contentWidth() * (.5f + delta / 360f)));
    int color = (int) packed;
    if (teamShape) {
      movingRect(x - 2, markerY - 2, x + 2, markerY + 2, color, 1);
    } else {
      movingRect(x - 1, markerY - 2, x + 1, markerY - 1, color, 1);
      movingRect(x - 2, markerY - 1, x + 2, markerY + 1, color, 1);
      movingRect(x - 1, markerY + 1, x + 1, markerY + 2, color, 1);
    }
  }
}
