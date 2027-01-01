package dev.replay.ui;

import dev.sapphire.text.T;
import dev.replay.api.CameraKey;
import dev.replay.api.CameraPose;
import dev.replay.api.Clip;
import dev.replay.api.Edits;
import dev.replay.api.FreeCamera;
import dev.replay.api.PlayerSession;
import dev.replay.api.Project;
import dev.replay.api.Spot;
import dev.replay.api.Style;
import dev.replay.api.Title;
import dev.replay.ui.kit.Look;
import dev.replay.ui.kit.Ui;
import dev.sapphire.replay.ReplayMods;
import dev.sui.Sui;
import dev.sui.hud.AbstractHudModule;
import dev.sui.hud.HudManager;
import dev.sui.hud.HudSpace;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/**
 * The preview, with the picture, titles that can be dragged, the path of the camera, and flying.
 */
final class Viewport {
  private static final float SNAP = 6, HANDLE = 4;

  private final EditorScreen screen;
  private final Desk desk;
  private Ui ui;

  float[] at = new float[4];
  private Project before;
  private float grabX, grabY, grabSize, grabReach;
  private float guideX = -1, guideY = -1;

  /**
   * The last view, from which the path is drawn.
   */
  private double ex, ey, ez, fx, fy, fz, rx, ry, rz, ux, uy, uz, reach;
  private float tiltWheel, zoomWheel;

  Viewport(EditorScreen screen, Desk desk) {
    this.screen = screen;
    this.desk = desk;
  }

  void draw(Ui ui, float[] at) {
    this.ui = ui;
    this.at = at;
    PlayerSession session = desk.session;
    if (session == null) return;
    Picture.session(ui, session, at, 0);
    Object place = "preview";
    ui.zone(place, at[0], at[1], at[2], at[3]).click(() -> {
      if (desk.flying()) grab(true);
      else if (!desk.empty()) desk.nothing();
      else screen.togglePlay();
    });
    boolean flying = desk.flying();
    if (Prefs.data.guides) guides();
    if (!session.playing() && session.settled() && (flying || desk.keyClip != 0)) path(session);
    guideX = guideY = -1;
    if (screen.exportPanel().moving) boxes();
    else if (!flying) titles();
    if (flying) hint(session.freeCamera());
  }

  /**
   * Draw a frame over each box of the HUD, which can be dragged and resized.
   */
  private void boxes() {
    HudManager hud = Sui.hud();
    HudSpace space = hud == null ? null : hud.sceneSpace();
    if (space == null) return;
    List<AbstractHudModule> there = new ArrayList<>();
    for (AbstractHudModule module : hud.modules()) if (module.movable() && ReplayMods.drawn().containsKey(module.name())) there.add(module);
    float unit = (float) (at[2] / space.width);
    for (AbstractHudModule module : there) {
      float[] b = ReplayMods.drawn().get(module.name());
      float x = at[0] + b[0] * unit, y = at[1] + b[1] * unit, w = b[2] * unit, h = b[3] * unit;
      Object id = Ui.key("hud box", module.name());
      float t = Math.max(ui.hot(id), ui.pressing(id) ? 1 : 0);
      ui.fill(x, y, w, h, 2, Look.alpha(Look.ACCENT, 0.16F * t));
      ui.outline(x - 1, y - 1, w + 2, h + 2, 2, Look.mix(0xB04F8DFF, Look.ACCENT_SOFT, t));
      ui.zone(id, x - 1, y - 1, w + 2, h + 2).tip("Drag to move, scroll to resize, right-click to reset")
          .press(() -> {
            grabX = ui.pressX() - x;
            grabY = ui.pressY() - y;
          })
          .drag((dx, dy, done) -> spot(module.name(), module.dragged(space, (dx - grabX - at[0]) / unit, (dy - grabY - at[1]) / unit, !ui.shift,
              (dx - at[0]) / unit, (dy - at[1]) / unit, there), done))
          .wheel(n -> spot(module.name(), module.resized(space, n > 0), true))
          .right(() -> spot(module.name(), null, true));
    }
  }

  private void spot(String name, float[] to, boolean done) {
    Style style = Prefs.style(desk.now());
    Map<String, Spot> spots = new HashMap<>(style.view.spots);
    if (to == null) spots.remove(name);
    else spots.put(name, new Spot((int) to[0], to[1], to[2], to[3]));
    screen.exportPanel().look(style.withView(style.view.withSpots(spots)), "spot " + name, done);
  }

  private void guides() {
    float x = at[0], y = at[1], w = at[2], h = at[3], cx = x + w / 2, cy = y + h / 2;
    for (int i = 1; i < 3; i++) {
      ui.rect(ui.snap(x + w * i / 3), y, ui.px, h, 0x66FFFFFF);
      ui.rect(x, ui.snap(y + h * i / 3), w, ui.px, 0x66FFFFFF);
    }
    ui.rect(cx - 7, ui.snap(cy), 14, ui.px, 0xB3FFFFFF);
    ui.rect(ui.snap(cx), cy - 7, ui.px, 14, 0xB3FFFFFF);
  }

  private float[] place(Title title) {
    int w = Math.round(at[2] / ui.px), h = Math.round(at[3] / ui.px);
    Titles.Box box = Titles.box(title, w, h);
    return box == null ? null : new float[] {at[0] + box.x * ui.px, at[1] + box.y * ui.px, box.w * ui.px, box.h * ui.px};
  }

  private void titles() {
    double time = desk.time();
    for (Title title : desk.now().titles) {
      if (time < title.start || time >= title.end) continue;
      float[] b = place(title);
      if (b == null) continue;
      Object id = Ui.key("handle", title.id);
      boolean chosen = desk.titles.contains(title.id);
      float t = ui.hot(id), on = ui.lit(id, chosen);
      if (t > 0.01F || on > 0.01F) ui.outline(b[0], b[1], b[2], b[3], 3, Look.alpha(Look.ACCENT_SOFT, Math.max(t * 0.6F, on)));
      ui.zone(id, b[0], b[1], b[2], b[3]).press(() -> desk.selectTitle(title.id)).doubleClick(screen::editTitle).drag((dx, dy, done) -> move(title, dx, dy, done));
      if (!chosen) continue;
      for (int i = 0; i < 4; i++) {
        float hx = b[0] + (i % 2) * b[2], hy = b[1] + (i / 2) * b[3];
        Object handle = Ui.key(id, i);
        float big = HANDLE + ui.hot(handle) * 1.2F;
        ui.fill(hx - big / 2 - 0.7F, hy - big / 2 - 0.7F, big + 1.4F, big + 1.4F, 1.5F, Look.alpha(Look.INK, on));
        ui.fill(hx - big / 2, hy - big / 2, big, big, 1.2F, Look.alpha(-1, on));
        ui.zone(handle, hx - 5, hy - 5, 10, 10).tip("Drag to resize").drag((dx, dy, done) -> resize(title, dx, dy, done));
      }
    }
    if (guideX >= 0) ui.rect(ui.snap(guideX), at[1], 1, at[3], Look.ACCENT);
    if (guideY >= 0) ui.rect(at[0], ui.snap(guideY), at[2], 1, Look.ACCENT);
  }

  private void move(Title title, float dx, float dy, boolean done) {
    if (before == null) {
      before = desk.now();
      grabX = title.x * at[2] + at[0] - ui.pressX();
      grabY = title.y * at[3] + at[1] - ui.pressY();
    }
    Title start = before.title(title.id);
    if (start == null) return;
    float[] b = place(start);
    float cx = dx + grabX, cy = dy + grabY;
    if (b != null && !ui.shift) {
      float sx = stick(cx, b[2], true, title.id), sy = stick(cy, b[3], false, title.id);
      cx += sx;
      cy += sy;
    }
    desk.live(Edits.update(before, start.withX((cx - at[0]) / at[2]).withY((cy - at[1]) / at[3])));
    if (done) finish();
  }

  /**
   * Returns how far to move for a side or the middle to meet that of the picture or another title.
   */
  private float stick(float centre, float size, boolean across, int id) {
    float best = SNAP, by = 0, line = -1, from = across ? at[0] : at[1], length = across ? at[2] : at[3];
    java.util.List<Float> lines = new java.util.ArrayList<>();
    for (int i = 0; i < 3; i++) lines.add(from + length * i / 2);
    double time = desk.time();
    for (Title other : before.titles) {
      if (other.id == id || time < other.start || time >= other.end) continue;
      float[] b = place(other);
      if (b != null) for (int i = 0; i < 3; i++) lines.add(across ? b[0] + b[2] * i / 2 : b[1] + b[3] * i / 2);
    }
    for (float one : lines)
      for (int side = -1; side <= 1; side++) {
        float gap = one - (centre + side * size / 2);
        if (Math.abs(gap) >= best) continue;
        best = Math.abs(gap);
        by = gap;
        line = one;
      }
    if (line >= 0) {
      if (across) guideX = line;
      else guideY = line;
    }
    return by;
  }

  private void resize(Title title, float dx, float dy, boolean done) {
    if (before == null) {
      before = desk.now();
      float[] b = place(title);
      if (b == null) return;
      grabX = b[0] + b[2] / 2;
      grabY = b[1] + b[3] / 2;
      grabSize = title.size;
      grabReach = Math.max(2, (float) Math.hypot(ui.pressX() - grabX, ui.pressY() - grabY));
    }
    Title start = before.title(title.id);
    if (start == null) return;
    float size = grabSize * (float) Math.hypot(dx - grabX, dy - grabY) / grabReach;
    desk.live(Edits.update(before, start.withSize(Math.round(size * 500) / 500F)));
    if (done) finish();
  }

  private void finish() {
    before = null;
    desk.commit();
  }

  /**
   * Undo the current drag of a title.
   *
   * @return Whether there was one.
   */
  boolean cancelDrag() {
    if (before == null) return false;
    before = null;
    desk.revert();
    return true;
  }

  private void eye(CameraPose pose) {
    ex = pose.x;
    ey = pose.y;
    ez = pose.z;
    double yaw = Math.toRadians(pose.yaw), pitch = Math.toRadians(pose.pitch), roll = Math.toRadians(pose.roll);
    fx = -Math.sin(yaw) * Math.cos(pitch);
    fy = -Math.sin(pitch);
    fz = Math.cos(yaw) * Math.cos(pitch);
    double ax = -Math.cos(yaw), az = -Math.sin(yaw), bx = -az * fy, by = az * fx - ax * fz, bz = ax * fy;
    rx = ax * Math.cos(roll) + bx * Math.sin(roll);
    ry = by * Math.sin(roll);
    rz = az * Math.cos(roll) + bz * Math.sin(roll);
    ux = bx * Math.cos(roll) - ax * Math.sin(roll);
    uy = by * Math.cos(roll);
    uz = bz * Math.cos(roll) - az * Math.sin(roll);
    reach = at[3] / 2 / Math.tan(Math.toRadians(pose.fov) / 2);
  }

  /**
   * Returns a position relative to the eye as right, up and forward in blocks.
   */
  private double[] seen(CameraPose p) {
    double dx = p.x - ex, dy = p.y - ey, dz = p.z - ez;
    return new double[] {dx * rx + dy * ry + dz * rz, dx * ux + dy * uy + dz * uz, dx * fx + dy * fy + dz * fz};
  }

  private void path(PlayerSession session) {
    Project p = desk.now();
    int index = desk.keyClip != 0 ? p.clips.indexOf(p.clip(desk.keyClip)) : p.clipIndexAt(desk.tick());
    if (index < 0) return;
    List<CameraKey> keys = Edits.activeKeys(p, index);
    if (keys.size() < 1) return;
    Clip clip = p.clips.get(index);
    eye(session.shownPose());
    ui.clip(at[0], at[1], at[2], at[3]);
    int from = Math.max(clip.start, keys.get(0).tick), to = Math.min(clip.end - 1, keys.get(keys.size() - 1).tick);
    double step = Math.max(1, (to - from) / 120.0);
    double[] last = null;
    ui.beginShapes();
    for (double tick = from; tick <= to + 0.001; tick += step) {
      CameraPose pose = session.pathPose(index, tick);
      double[] now = pose == null ? null : seen(pose);
      if (last != null && now != null) segment(last, now);
      last = now;
    }
    ui.endShapes();
    for (CameraKey key : keys) {
      if (key.playerView || key.tick < clip.start || key.tick >= clip.end) continue;
      double[] s = seen(key.pose);
      if (s[2] < 0.6) continue;
      float px = (float) (at[0] + at[2] / 2 + s[0] / s[2] * reach), py = (float) (at[1] + at[3] / 2 - s[1] / s[2] * reach);
      boolean on = desk.keyClip == clip.id && desk.keyTick == key.tick;
      Object id = Ui.key("path key", key.tick);
      float r = (float) Math.max(4, Math.min(8, 40 / s[2])) + ui.hot(id);
      double yaw = Math.toRadians(key.pose.yaw), pitch = Math.toRadians(key.pose.pitch);
      double[] ahead = seen(new CameraPose(key.pose.x - Math.sin(yaw) * Math.cos(pitch) * 1.2, key.pose.y - Math.sin(pitch) * 1.2,
          key.pose.z + Math.cos(yaw) * Math.cos(pitch) * 1.2, 0, 0, 0, 70));
      ui.beginShapes();
      segment(s, ahead);
      ui.endShapes();
      ui.gem(px, py, r + 1.4F, 0, on ? -1 : Look.INK);
      ui.gem(px, py, r, 0, on ? Look.ACCENT_SOFT : Look.ACCENT);
      ui.zone(id, px - 6, py - 6, 12, 12).tip("Camera key").click(() -> {
        desk.selectKey(clip.id, key.tick);
        desk.seek(desk.now().timelineTick(desk.now().clips.indexOf(desk.now().clip(clip.id)), key.tick));
      });
    }
    ui.unclip();
  }

  /**
   * Draw a line between two points relative to the eye.
   *
   * <p>What is behind the eye is cut off, and what is close fades.
   */
  private void segment(double[] a, double[] b) {
    double near = 0.35;
    if (a[2] < near && b[2] < near) return;
    if (a[2] < near || b[2] < near) {
      double t = (near - a[2]) / (b[2] - a[2]);
      double[] cut = {a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, near};
      if (a[2] < near) a = cut;
      else b = cut;
    }
    float cx = at[0] + at[2] / 2, cy = at[1] + at[3] / 2, x1 = (float) (cx + a[0] / a[2] * reach), y1 = (float) (cy - a[1] / a[2] * reach);
    float x2 = (float) (cx + b[0] / b[2] * reach), y2 = (float) (cy - b[1] / b[2] * reach), far = 4000;
    if (Math.abs(x1) > far || Math.abs(y1) > far || Math.abs(x2) > far || Math.abs(y2) > far) return;
    int alpha = (int) (Math.min(1, (a[2] + b[2]) / 4) * 230);
    ui.line(x1, y1, x2, y2, 2.6F, alpha / 2 << 24);
    ui.line(x1, y1, x2, y2, 1.4F, alpha << 24 | Look.ACCENT_SOFT & 0xFFFFFF);
  }

  static boolean grabbed() {
    return Mouse.isGrabbed();
  }

  void grab(boolean on) {
    if (on == Mouse.isGrabbed()) return;
    Mouse.setGrabbed(on);
    Mouse.getDX();
    Mouse.getDY();
    if (!on) Mouse.setCursorPosition(Math.round((at[0] + at[2] / 2) / ui.px), Math.round((ui.h - at[1] - at[3] / 2) / ui.px));
  }

  void fly(boolean on) {
    PlayerSession session = desk.session;
    if (session == null) return;
    session.freeCamera().on(on);
    if (on) session.freeCamera().speed(Prefs.data.flySpeed);
    grab(on);
  }

  /**
   * Invoked every frame while the mouse controls the camera.
   */
  void steer(double seconds) {
    if (desk.session == null || !desk.flying() || !Mouse.isGrabbed()) return;
    FreeCamera camera = desk.session.freeCamera();
    float roll = axis(Keyboard.KEY_E, Keyboard.KEY_Q), zoom = axis(Keyboard.KEY_Z, Keyboard.KEY_X);
    // a notch is two degrees, applied for as long as that takes at the speed of the keys
    double notch = 2 / 45.0, zoomNotch = 2 / 30.0;
    float rollNow = roll, zoomNow = zoom;
    if (tiltWheel != 0 && seconds > 0) {
      rollNow = (float) Math.max(-1, Math.min(1, roll + tiltWheel * notch / seconds));
      tiltWheel -= (rollNow - roll) * seconds / notch;
      if (Math.abs(tiltWheel) < 0.01F) tiltWheel = 0;
    }
    if (zoomWheel != 0 && seconds > 0) {
      zoomNow = (float) Math.max(-1, Math.min(1, zoom + zoomWheel * zoomNotch / seconds));
      zoomWheel -= (zoomNow - zoom) * seconds / zoomNotch;
      if (Math.abs(zoomWheel) < 0.01F) zoomWheel = 0;
    }
    camera.steer(seconds, Mouse.getDX(), Mouse.getDY(), axis(Keyboard.KEY_W, Keyboard.KEY_S), axis(Keyboard.KEY_D, Keyboard.KEY_A),
        axis(Keyboard.KEY_SPACE, Keyboard.KEY_LSHIFT), rollNow, zoomNow, screen.isDown(Keyboard.KEY_LCONTROL));
  }

  private float axis(int more, int less) {
    return (screen.isDown(more) ? 1 : 0) - (screen.isDown(less) ? 1 : 0);
  }

  void wheel(float notches) {
    if (screen.isDown(Keyboard.KEY_LMENU)) tiltWheel += notches;
    else if (screen.isDown(Keyboard.KEY_LCONTROL)) zoomWheel += notches;
    else {
      FreeCamera camera = desk.session.freeCamera();
      camera.speed(Math.max(0, Math.min(0.2F, camera.speed() + notches * 0.005F)));
      Prefs.data.flySpeed = camera.speed();
      Prefs.save();
    }
  }

  /**
   * Whether a key is used for flying while the mouse controls the camera.
   */
  static boolean takes(int key) {
    return key == Keyboard.KEY_W || key == Keyboard.KEY_A || key == Keyboard.KEY_S || key == Keyboard.KEY_D || key == Keyboard.KEY_SPACE
        || key == Keyboard.KEY_LSHIFT || key == Keyboard.KEY_LCONTROL || key == Keyboard.KEY_Q || key == Keyboard.KEY_E
        || key == Keyboard.KEY_Z || key == Keyboard.KEY_X || key == Keyboard.KEY_LMENU;
  }

  private void hint(FreeCamera camera) {
    boolean held = Mouse.isGrabbed();
    String first = held ? "WASD to fly, mouse to look, scroll for speed" : "Click the preview to keep flying";
    String second = held ? "I adds a key, Q E tilt, Z X zoom, R levels, Esc frees the mouse" : "F or Esc ends the free camera";
    String speed = held ? T.f("%s blocks/s", T.number(Words.number(camera.blocksPerSecond(), 1))) : "";
    float room = at[2] - 30, w = Math.min(room, Math.max(ui.width(first) + (held ? ui.digitsWidth(speed, 10) + 14 : 0), ui.width(second, 9)));
    float h = 34, x = at[0] + (at[2] - w) / 2 - 11, y = at[1] + at[3] - h - 8;
    ui.fill(x, y, w + 22, h, 8, 0xD80B0D12);
    ui.outline(x, y, w + 22, h, 8, 0x26FFFFFF);
    ui.text(ui.trim(first, w - (held ? ui.digitsWidth(speed, 10) + 8 : 0)), x + 11, y + 11, Look.TEXT);
    if (held) ui.digits(speed, x + 11 + w - ui.digitsWidth(speed, 10), y + 11, 10, Look.ACCENT_SOFT);
    ui.text(ui.trim(second, w, 9), x + 11, y + 23.5F, 9, Look.MUTED);
  }
}
