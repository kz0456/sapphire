package dev.replay.ui.kit;

import dev.sapphire.text.T;
import dev.sui.gui.Glyphs;
import dev.sui.gui.UiClock;
import dev.sui.gui.UiWidgets;
import dev.sui.sapphire.Gfx;
import dev.sui.sapphire.Motion;
import dev.sui.sapphire.Soft;
import dev.sui.sapphire.Spring;
import dev.sui.sapphire.Type;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;

/**
 * One frame of a screen in canvas units, which are the same size as on the Mods page at any GUI scale.
 *
 * <p>Everything is drawn again each frame. What has to be remembered, such as eased values and zones that react to the
 * mouse, is kept by an ID. Mouse events go to the zones of the last frame, so a click counts even if it is shorter than
 * a frame.
 */
public final class Ui {
  private static final float CANVAS_W = 720, CANVAS_H = 405;
  private static final double[] ROLL_CURVE = {0.3, 1.25, 0.5, 1};

  /**
   * The size of the canvas, of one unit in GUI units, and of one device pixel in canvas units.
   */
  public float w, h, k, px;
  private float unit;
  private int guiScale;

  /**
   * The position of the pointer.
   */
  public float mx = -1000, my = -1000;
  public boolean ctrl, shift, alt;

  /**
   * The time of the animation clock in nanoseconds, and the time motion that starts now is measured from.
   */
  public long now, began;
  public float dt;

  /**
   * The opacity every color is multiplied by.
   */
  public float fade = 1;

  /**
   * Whether zones added now react to the mouse.
   *
   * <p>They do not on a page that is closing or covered.
   */
  public boolean live = true;
  private long frame, frameAt, movedUntil;

  private static final class Eased {
    float[] values = new float[4];
    int known;
    long used;
  }

  private final Map<Object, Eased> eased = new HashMap<>();
  private final Map<Object, Zone> zones = new HashMap<>();
  private List<Zone> order = new ArrayList<>();
  private Zone held, hovered;
  private int heldButton;
  private boolean dragged;
  private float pressX, pressY;
  private Object lastClick;
  private long lastClickAt, tipAt;
  private Object tipFor;
  private TextBox focus;
  private float[] focusBox = new float[4];
  private long focusFrame;

  public void begin() {
    Minecraft mc = Minecraft.getMinecraft();
    unit = Math.min(mc.displayWidth / CANVAS_W, mc.displayHeight / CANVAS_H);
    if (unit <= 0) unit = 1;
    unit = Math.min(unit * 1.04F, Math.max(T.dense() ? 1.5F : 1, unit * 0.70F));
    guiScale = Gfx.guiScale();
    k = unit / guiScale;
    px = 1 / unit;
    w = mc.displayWidth / unit;
    h = mc.displayHeight / unit;
    now = UiClock.nanos();
    dt = frameAt == 0 ? 0 : Math.max(0, Math.min(0.1F, (now - frameAt) / 1.0e9F));
    began = now - (frameAt == 0 ? 0 : Math.max(0, Math.min(50_000_000L, now - frameAt)));
    frameAt = now;
    frame++;
    order.clear();
    fade = 1;
    live = true;
    clipDepth = 0;
  }

  public void end() {
    while (clipDepth > 0) unclip();
    // its page is gone
    if (focus != null && focusFrame != frame) focus(null);
    Zone at = held != null ? held : find(mx, my);
    if (at != hovered) hovered = at;
    if (frame % 300 != 0) return;
    for (Iterator<Eased> all = eased.values().iterator(); all.hasNext(); ) if (all.next().used < frame - 300) all.remove();
    for (Iterator<Zone> all = zones.values().iterator(); all.hasNext(); ) if (all.next().frame < frame - 300) all.remove();
  }

  /**
   * Keep drawing at the full frame rate for a while, as something moves.
   */
  public void moving(float seconds) {
    movedUntil = Math.max(movedUntil, now + (long) (seconds * 1.0e9));
  }

  public boolean busy() {
    return held != null || UiClock.nanos() < movedUntil;
  }

  public float approach(float value, float target, float seconds) {
    float gap = target - value;
    if (gap == 0) return target;
    moving(0.05F);
    if (Math.abs(gap) < 0.004F) return target;
    return value + gap * (1 - (float) Math.exp(-dt * 4.6F / seconds));
  }

  /**
   * Returns a value that glides to its target.
   *
   * @param from Where it starts. It starts on the target by default.
   */
  public float ease(Object id, int channel, float target, float seconds, float from) {
    Eased e = eased.get(id);
    if (e == null) eased.put(id, e = new Eased());
    e.used = frame;
    if (channel >= e.values.length) e.values = java.util.Arrays.copyOf(e.values, channel + 4);
    if ((e.known >> channel & 1) == 0) {
      e.known |= 1 << channel;
      e.values[channel] = from;
      if (from == target) return target;
    }
    return e.values[channel] = approach(e.values[channel], target, seconds);
  }

  public float ease(Object id, int channel, float target, float seconds) {
    return ease(id, channel, target, seconds, target);
  }

  /**
   * Set an eased value without a glide.
   */
  public void set(Object id, int channel, float value) {
    Eased e = eased.get(id);
    if (e == null) eased.put(id, e = new Eased());
    if (channel >= e.values.length) e.values = java.util.Arrays.copyOf(e.values, channel + 4);
    e.known |= 1 << channel;
    e.used = frame;
    e.values[channel] = value;
  }

  /**
   * The channels used by the widgets. Others can use 4 and up.
   */
  private static final int HOT = 0, LIT = 1, KNOB = 2, ROLL = 3;

  /**
   * Returns how much a zone is hovered, from 0 to 1.
   */
  public float hot(Object id) {
    return hot(id, over(id));
  }

  public float hot(Object id, boolean on) {
    return ease(id, HOT, on ? 1 : 0, on ? Look.HOVER : Look.HOVER_OUT);
  }

  public float lit(Object id, boolean on) {
    return ease(id, LIT, on ? 1 : 0, Look.SWITCH);
  }

  /**
   * Returns how much of {@code seconds} has passed since {@code start}, from 0 to 1.
   *
   * <p>This is 1 if {@code start} is 0, which means nothing was started.
   */
  public float since(long start, float seconds) {
    if (start == 0) return 1;
    float t = (now - start) / 1.0e9F / seconds;
    if (t < 1) moving(0.05F);
    return Math.max(0, Math.min(1, t));
  }

  /**
   * Returns how far something that started at {@code start} got on a spring, from 0 to 1 and slightly past it.
   *
   * @param past How far it may shoot past its place on a way of {@code far}, in canvas units.
   */
  public float spring(long start, double rate, double past, double far) {
    if (sprung(start)) return 1;
    moving(0.05F);
    return (float) new Spring(0, rate, Spring.damping(past, far)).to(1, 0).at((now - start) / 1.0e9);
  }

  /**
   * Whether anything that started at {@code start} on a spring has come to rest.
   */
  public boolean sprung(long start) {
    return start == 0 || now - start > 700_000_000L;
  }

  public Zone zone(Object id, float x, float y, float zw, float zh) {
    Zone zone = zones.get(id);
    if (zone == null) zones.put(id, zone = new Zone(id));
    zone.clear();
    zone.frame = frame;
    float x2 = x + zw, y2 = y + zh;
    if (clipDepth > 0) {
      float[] c = clips[clipDepth - 1];
      x = Math.max(x, c[0]);
      y = Math.max(y, c[1]);
      x2 = Math.min(x2, c[2]);
      y2 = Math.min(y2, c[3]);
    }
    zone.x = x;
    zone.y = y;
    zone.w = Math.max(0, x2 - x);
    zone.h = Math.max(0, y2 - y);
    if (live) order.add(zone);
    return zone;
  }

  /**
   * Add a zone that stops clicks from reaching what was drawn so far.
   */
  public Zone block(Object id, float x, float y, float zw, float zh) {
    return zone(id, x, y, zw, zh).wheel(n -> { });
  }

  public boolean over(Object id) {
    return hovered != null && hovered.id.equals(id) && hovered.frame >= frame - 1;
  }

  public boolean holding(Object id) {
    return held != null && dragged && held.id.equals(id);
  }

  /**
   * Whether the button is down on something, even before it is dragged.
   */
  public boolean pressing(Object id) {
    return held != null && held.id.equals(id);
  }

  public boolean holding() {
    return held != null;
  }

  /**
   * Returns where the held button was pressed.
   */
  public float pressX() {
    return pressX;
  }

  public float pressY() {
    return pressY;
  }

  public static boolean inside(float x, float y, float bw, float bh, float mx, float my) {
    return mx >= x && my >= y && mx < x + bw && my < y + bh;
  }

  public boolean pointer(float x, float y, float bw, float bh) {
    return inside(x, y, bw, bh, mx, my);
  }

  private Zone find(float x, float y) {
    for (int i = order.size() - 1; i >= 0; i--) if (order.get(i).has(x, y)) return order.get(i);
    return null;
  }

  public void point(float x, float y) {
    if (x != mx || y != my) movedUntil = Math.max(movedUntil, UiClock.nanos() + 400_000_000L);
    mx = x;
    my = y;
    if (held == null) {
      hovered = find(x, y);
      return;
    }
    if (!dragged && Math.abs(x - pressX) + Math.abs(y - pressY) > 2.5F) dragged = true;
    if (dragged && held.drag != null) held.drag.at(x, y, false);
  }

  public void press(int button) {
    movedUntil = Math.max(movedUntil, UiClock.nanos() + 400_000_000L);
    tipFor = null;
    if (focus != null && !inside(focusBox[0], focusBox[1], focusBox[2], focusBox[3], mx, my)) {
      TextBox left = focus;
      focus(null);
      left.done();
    }
    if (held != null) return;
    Zone zone = find(mx, my);
    if (zone == null) return;
    if (button == 1 && !zone.disabled && zone.right != null) zone.right.run();
    if (button != 0) return;
    held = zone;
    heldButton = button;
    dragged = false;
    pressX = mx;
    pressY = my;
    if (zone.press != null && !zone.disabled) zone.press.run();
  }

  public void release(int button) {
    if (held == null || button != heldButton) return;
    Zone zone = held;
    held = null;
    if (dragged && zone.drag != null) {
      zone.drag.at(mx, my, true);
      hovered = find(mx, my);
      return;
    }
    if (zone.disabled || !zone.has(mx, my)) return;
    long at = System.nanoTime();
    boolean twice = zone.id.equals(lastClick) && at - lastClickAt < 350_000_000L;
    lastClick = twice ? null : zone.id;
    lastClickAt = at;
    if (twice && zone.doubleClick != null) zone.doubleClick.run();
    else if (zone.click != null) zone.click.run();
  }

  /**
   * Whether something is being dragged rather than only held.
   */
  public boolean dragging() {
    return held != null && dragged;
  }

  /**
   * Drop what is being dragged without ending the drag.
   *
   * @return Whether there was something.
   */
  public boolean abandon() {
    if (!dragging()) return false;
    held = null;
    return true;
  }

  /**
   * Drop what is being dragged as if the button was released.
   */
  public void drop() {
    if (held != null) release(heldButton);
  }

  void wheel(float notches) {
    movedUntil = Math.max(movedUntil, UiClock.nanos() + 400_000_000L);
    for (int i = order.size() - 1; i >= 0; i--) {
      Zone zone = order.get(i);
      if (zone.wheel == null || !zone.has(mx, my)) continue;
      zone.wheel.by(notches);
      return;
    }
  }

  public TextBox focus() {
    return focus;
  }

  public void focus(TextBox box) {
    focus = box;
    if (box == null) return;
    box.focused();
    focusFrame = frame + 1;
    focusBox = new float[] {-1e6F, -1e6F, 2e6F, 2e6F};
    moving(0.3F);
  }

  /**
   * Draw a text box with its frame, text and caret.
   *
   * <p>The {@code id} of the box is its place.
   */
  public void field(TextBox box, float x, float y, float bw, float bh, String icon) {
    boolean focused = focus == box;
    float on = lit(box, focused), t = hot(box);
    fill(x, y, bw, bh, 5, Look.FIELD);
    outline(x, y, bw, bh, 5, Look.mix(Look.mix(0xFF2D333E, Look.TILE_EDGE_HOT, t), 0xFF619EFF, on));
    float left = x + (icon == null ? 7 : 24);
    if (icon != null) icon(icon, x + 7, y + (bh - 11) / 2, 11, Look.mix(0xFF8D98AA, Look.MUTED, on));
    boolean clears = icon != null && !box.text().isEmpty();
    float room = x + bw - 7 - left - (clears ? 13 : 0);
    zone(box, x, y, bw, bh).click(() -> {
      if (focus != box) focus(box);
      caret(box, left, mx, room, false);
    }).doubleClick(box::selectAll).drag((dx, dy, done) -> {
      if (focus != box) focus(box);
      caret(box, left, dx, room, true);
    });
    bare(box, left, y + bh / 2, room, 10, Look.TEXT);
    if (focused) {
      focusFrame = frame;
      focusBox = new float[] {x, y, bw, bh};
    }
    if (!clears) return;
    Object clear = key(box, "clear");
    zone(clear, x + bw - 18, y, 18, bh).click(() -> {
      box.text("");
      if (box.typing != null) box.typing.to("");
    });
    icon("x", x + bw - 15, y + (bh - 9) / 2, 9, Look.mix(Look.DIM, Look.TEXT, hot(clear)));
  }

  /**
   * Draw only the text, selection and caret, scrolled to keep the caret inside {@code room}.
   */
  private void bare(TextBox box, float x, float cy, float room, float em, int color) {
    String text = box.text().replace('\n', '\u21B5');
    boolean focused = focus == box;
    if (text.isEmpty() && !focused) {
      text(trim(box.placeholder, room, em), x, cy, em, 0xFF7F8A9E);
      return;
    }
    if (!focused) {
      text(T.raw(trim(T.raw(text), room, em)), x, cy, em, color);
      return;
    }
    int start = start(box, text, room, em), end = text.length();
    while (end > box.caret && end > start && width(text.substring(start, end), em) > room) end--;
    if (box.from() != box.to()) {
      int from = Math.max(start, box.from()), to = Math.min(end, box.to());
      if (to > from) rect(x + width(text.substring(start, from), em), cy - 6, width(text.substring(from, to), em), 12, 0x664F8DFF);
    }
    text(T.raw(text.substring(start, end)), x, cy, em, color);
    if ((System.nanoTime() - box.touched) / 530_000_000L % 2 == 0)
      rect(snap(x + width(text.substring(start, box.caret), em) + 0.5F), cy - 6, Math.max(px, 0.75F), 12, Look.TEXT);
  }

  private int start(TextBox box, String text, float room, float em) {
    int start = 0;
    if (focus == box) while (start < box.caret && width(text.substring(start, box.caret), em) > room - 2) start++;
    return start;
  }

  private void caret(TextBox box, float left, float at, float room, boolean select) {
    String text = box.text().replace('\n', '\u21B5');
    int start = start(box, text, room, 10), i = start;
    while (i < text.length() && left + width(text.substring(start, i + 1), 10) - width(text.substring(i, i + 1), 10) / 2 < at) i++;
    box.caret = i;
    if (!select && !shift) box.anchor = i;
    box.touched = System.nanoTime();
  }

  public int a(int argb) {
    if (fade >= 0.999F) return argb;
    return Math.round((argb >>> 24) * Math.max(0, fade)) << 24 | argb & 0xFFFFFF;
  }

  /**
   * Returns a value rounded to whole device pixels, which keeps moving things sharp.
   */
  public float snap(float units) {
    return Math.round(units / px) * px;
  }

  public void rect(float x, float y, float rw, float rh, int argb) {
    argb = a(argb);
    if (argb >>> 24 != 0) Soft.rect(x * k, y * k, rw * k, rh * k, argb);
  }

  public void fill(float x, float y, float rw, float rh, float r, int argb) {
    argb = a(argb);
    if (argb >>> 24 != 0 && rw > 0 && rh > 0) Soft.rounded(x * k, y * k, rw * k, rh * k, Math.min(r, Math.min(rw, rh) / 2) * k, argb, 1F / guiScale);
  }

  public void outline(float x, float y, float rw, float rh, float r, int argb) {
    argb = a(argb);
    if (argb >>> 24 != 0 && rw > 0 && rh > 0) Soft.line(x * k, y * k, rw * k, rh * k, r * k, argb, 1F / guiScale);
  }

  public void gem(float cx, float cy, float r, float degrees, int argb) {
    argb = a(argb);
    if (argb >>> 24 != 0) Soft.gem(cx * k, cy * k, r * k, degrees, argb, 1F / guiScale);
  }

  /**
   * Draw a box shaded from {@code first} at the top to {@code second} at the bottom.
   */
  public void shade(float x, float y, float rw, float rh, int first, int second) {
    beginShapes();
    quad(x, y, first, x, y + rh, second, x + rw, y + rh, second, x + rw, y, first);
    endShapes();
  }

  public void beginShapes() {
    Gfx.beginColor();
  }

  public void endShapes() {
    Gfx.endColor();
  }

  /**
   * Draw a flat box between {@code beginShapes} and {@code endShapes}.
   *
   * <p>This is cheap enough for hundreds of them.
   */
  public void bar(float x, float y, float rw, float rh, int argb) {
    quad(x, y, argb, x, y + rh, argb, x + rw, y + rh, argb, x + rw, y, argb);
  }

  public void quad(float x1, float y1, int c1, float x2, float y2, int c2, float x3, float y3, int c3, float x4, float y4, int c4) {
    vertex(x1, y1, c1);
    vertex(x2, y2, c2);
    vertex(x3, y3, c3);
    vertex(x4, y4, c4);
  }

  private void vertex(float x, float y, int argb) {
    argb = a(argb);
    Gfx.vertex(x * k, y * k, (argb >> 16 & 255) / 255F, (argb >> 8 & 255) / 255F, (argb & 255) / 255F, (argb >>> 24) / 255F);
  }

  /**
   * Draw a line with soft edges between {@code beginShapes} and {@code endShapes}.
   */
  public void line(float x1, float y1, float x2, float y2, float thick, int argb) {
    float dx = x2 - x1, dy = y2 - y1, length = (float) Math.sqrt(dx * dx + dy * dy);
    if (length < 1e-4F) return;
    float nx = -dy / length, ny = dx / length, in = Math.max(0, thick / 2 - px / 2), out = thick / 2 + px / 2;
    int clear = argb & 0xFFFFFF;
    quad(x1 - nx * in, y1 - ny * in, argb, x1 + nx * in, y1 + ny * in, argb, x2 + nx * in, y2 + ny * in, argb, x2 - nx * in, y2 - ny * in, argb);
    quad(x1 + nx * in, y1 + ny * in, argb, x1 + nx * out, y1 + ny * out, clear, x2 + nx * out, y2 + ny * out, clear, x2 + nx * in, y2 + ny * in, argb);
    quad(x1 - nx * out, y1 - ny * out, clear, x1 - nx * in, y1 - ny * in, argb, x2 - nx * in, y2 - ny * in, argb, x2 - nx * out, y2 - ny * out, clear);
  }

  /**
   * Draw the sign of something that opens in place, which points right while {@code turn} is 0 and down at 1.
   */
  public void arrow(float cx, float cy, float turn, int argb) {
    double angle = Math.PI / 2 * turn;
    float cos = (float) Math.cos(angle), sin = (float) Math.sin(angle), tx = cx + 1.5F * cos, ty = cy + 1.5F * sin;
    beginShapes();
    for (int side = -1; side <= 1; side += 2) line(tx, ty, cx - 1.5F * cos - 3 * side * sin, cy - 1.5F * sin + 3 * side * cos, 1.15F, argb);
    endShapes();
  }

  private static final int ARC = 6;

  /**
   * Draw a picture with round corners.
   *
   * <p>{@code u} and {@code v} are those of its top left and bottom right.
   */
  public void image(int texture, float x, float y, float rw, float rh, float r, float u0, float v0, float u1, float v1, int argb) {
    argb = a(argb);
    if (texture == 0 || argb >>> 24 == 0 || rw <= 0 || rh <= 0) return;
    Native.beginImage(texture, argb);
    if (r <= 0) {
      corner(x, y, x, y, rw, rh, u0, v0, u1, v1);
      corner(x, y + rh, x, y, rw, rh, u0, v0, u1, v1);
      corner(x + rw, y + rh, x, y, rw, rh, u0, v0, u1, v1);
      corner(x + rw, y, x, y, rw, rh, u0, v0, u1, v1);
    } else {
      int points = 4 * (ARC + 1);
      float lastX = 0, lastY = 0, cx = x + rw / 2, cy = y + rh / 2;
      for (int i = 0; i <= points; i++) {
        int n = i % points, c = n / (ARC + 1);
        double angle = Math.PI + Math.PI / 2 * (c + (n % (ARC + 1)) / (double) ARC);
        float ax = (c == 0 || c == 3 ? x + r : x + rw - r) + (float) Math.cos(angle) * r;
        float ay = (c < 2 ? y + r : y + rh - r) + (float) Math.sin(angle) * r;
        if (i > 0) {
          corner(cx, cy, x, y, rw, rh, u0, v0, u1, v1);
          corner(ax, ay, x, y, rw, rh, u0, v0, u1, v1);
          corner(lastX, lastY, x, y, rw, rh, u0, v0, u1, v1);
          corner(lastX, lastY, x, y, rw, rh, u0, v0, u1, v1);
        }
        lastX = ax;
        lastY = ay;
      }
    }
    Native.endImage();
  }

  private void corner(float px, float py, float x, float y, float rw, float rh, float u0, float v0, float u1, float v1) {
    Native.vertex(px * k, py * k, u0 + (u1 - u0) * (px - x) / rw, v0 + (v1 - v0) * (py - y) / rh);
  }

  /**
   * Draw a line icon in a square.
   */
  public void icon(String icon, float x, float y, float size, int color) {
    color = a(color);
    if (color >>> 24 != 0) Glyphs.draw(icon, x * k, y * k, size * k, color, guiScale);
  }

  /**
   * Draw text from {@code x} with its capitals centered on {@code cy}.
   *
   * <p>A leading "§l" selects the bold font.
   */
  public void text(String s, float x, float cy, float em, int color) {
    color = a(color);
    if (color >>> 24 >= 6) Type.left(s, x * k, cy * k, legible(s, em) * k, color);
  }

  public void text(String s, float x, float cy, int color) {
    text(s, x, cy, 10, color);
  }

  public void centered(String s, float cx, float cy, float em, int color) {
    color = a(color);
    if (color >>> 24 >= 6) Type.label(s, cx * k, cy * k, legible(s, em) * k, color);
  }

  public void right(String s, float x, float cy, float em, int color) {
    text(s, x - width(s, em), cy, em, color);
  }

  public float width(String s, float em) {
    return Type.width(s, legible(s, em) * k) / k;
  }

  /**
   * Returns a size at which a text is readable.
   *
   * <p>Japanese, Korean and Chinese letters blur when they are smaller, and other text keeps its size.
   */
  private static float legible(String s, float em) {
    if (em >= 9.5F || !T.dense()) return em;
    String shown = T.t(s);
    for (int i = 0; i < shown.length(); i++) if (shown.charAt(i) >= '\u2e80') return 9.5F;
    return em;
  }

  public float width(String s) {
    return width(s, 10);
  }

  /**
   * Draw a number with every digit in a cell of the same width, which stops it from jumping.
   *
   * @return The width.
   */
  public float digits(String s, float x, float cy, float em, int color) {
    float cell = cell('0', em), at = x;
    for (int i = 0; i < s.length(); i++) {
      char c = s.charAt(i);
      float own = cell(c, em), step = c >= '0' && c <= '9' ? cell : own;
      text(c < 128 ? ASCII[c] : String.valueOf(c), at + (step - own) / 2, cy, em, color);
      at += step;
    }
    return at - x;
  }

  public float digitsWidth(String s, float em) {
    float cell = cell('0', em), sum = 0;
    for (int i = 0; i < s.length(); i++) {
      char c = s.charAt(i);
      sum += c >= '0' && c <= '9' ? cell : cell(c, em);
    }
    return sum;
  }

  /**
   * Returns the width of a letter.
   *
   * <p>The font rounds widths up to whole units, so ten of them are measured.
   */
  private float cell(char c, float em) {
    return width(c < 128 ? TENS[c] : String.valueOf(c), em) / (c < 128 ? 10 : 1);
  }

  private static final String[] ASCII = new String[128], TENS = new String[128];
  static {
    for (int i = 0; i < 128; i++) {
      ASCII[i] = String.valueOf((char) i);
      StringBuilder ten = new StringBuilder();
      while (ten.length() < 10) ten.append((char) i);
      TENS[i] = ten.toString();
    }
  }

  public String trim(String s, float room, float em) {
    s = T.t(s);
    if (width(s, em) <= room) return s;
    int low = 0, high = s.length();
    while (low < high) {
      int middle = (low + high + 1) / 2;
      if (width(s.substring(0, middle) + "...", em) <= room) low = middle;
      else high = middle - 1;
    }
    return low == 0 ? "" : s.substring(0, low).trim() + "...";
  }

  public String trim(String s, float room) {
    return trim(s, room, 10);
  }

  public List<String> wrap(String s, float room, float em) {
    return T.wrap(T.t(s), room, line -> width(line, em));
  }

  /**
   * Draw several lines of text.
   *
   * @param y The top of the text.
   * @return The height.
   */
  public float paragraph(String s, float x, float y, float room, float em, int color) {
    List<String> lines = wrap(s, room, em);
    float step = em * (T.dense() ? 1.45F : 1.35F);
    for (int i = 0; i < lines.size(); i++) text(trim(lines.get(i), room, em), x, y + (i + 0.5F) * step, em, color);
    return lines.size() * step;
  }

  private final float[][] clips = new float[8][];
  private int clipDepth;

  public void clip(float x, float y, float cw, float ch) {
    float x2 = x + cw, y2 = y + ch;
    if (clipDepth > 0) {
      float[] outer = clips[clipDepth - 1];
      x = Math.max(x, outer[0]);
      y = Math.max(y, outer[1]);
      x2 = Math.min(x2, outer[2]);
      y2 = Math.min(y2, outer[3]);
    }
    clips[clipDepth++] = new float[] {x, y, Math.max(x, x2), Math.max(y, y2)};
    applyClip();
  }

  public void unclip() {
    clipDepth--;
    if (clipDepth > 0) applyClip();
    else UiWidgets.endClip();
  }

  private void applyClip() {
    float[] c = clips[clipDepth - 1];
    int left = Math.round(c[0] * unit), top = Math.round(c[1] * unit);
    UiWidgets.clipDevice(left, top, Math.round(c[2] * unit) - left, Math.round(c[3] * unit) - top);
  }

  /**
   * Fade the top and bottom of a list into {@code color} where it continues.
   */
  public void edges(Scroll scroll, float x, float y, float rw, float rh, int color) {
    float top = Math.min(1, scroll.at / 12), bottom = Math.min(1, (scroll.max - scroll.at) / 12);
    int clear = color & 0xFFFFFF;
    if (top > 0.01F) shade(x, y, rw, 12, Look.alpha(color, top), clear);
    if (bottom > 0.01F) shade(x, y + rh - 12, rw, 12, clear, Look.alpha(color, bottom));
  }

  public void scrollbar(Scroll scroll, float x, float y, float sh, float content) {
    if (scroll.max <= 0) return;
    float thumb = Math.max(14, sh * sh / content), top = y + scroll.at / scroll.max * (sh - thumb);
    float t = hot(scroll);
    fill(x - t, top, 2 + t, thumb, 1 + t / 2, Look.mix(0x38FFFFFF, 0x8CFFFFFF, t));
    if (!holding(scroll)) barGrab = my - top;
    float range = Math.max(1, sh - thumb);
    zone(scroll, x - 4, y, 9, sh).drag((dx, dy, done) -> scroll.jump(Math.max(0, Math.min(1, (dy - y - Math.max(0, Math.min(thumb, barGrab))) / range)) * scroll.max));
  }

  private float barGrab;

  /**
   * Returns an ID made of two parts.
   */
  public static Object key(Object a, Object b) {
    return java.util.Arrays.asList(a, b);
  }

  public static final int RAISED = 0, QUIET = 1, PRIMARY = 2, DANGEROUS = 3;

  public float buttonWidth(String label, String icon) {
    return (label.isEmpty() ? 0 : width(label)) + (icon == null ? 0 : label.isEmpty() ? 11 : 16) + 18;
  }

  /**
   * Returns the width of a button.
   *
   * @param least The width for the English word. Longer words get the room they need.
   */
  public float buttonWidth(String label, String icon, float least) {
    return Math.max(least, (float) Math.ceil(buttonWidth(label, icon) - 4));
  }

  public Zone button(Object id, String label, String icon, float x, float y, float bw, float bh, int style, boolean enabled, Runnable action) {
    float t = enabled ? hot(id) : hot(id, false), can = ease(id, 1, enabled ? 1 : 0, Look.SWITCH);
    float keep = fade;
    fade *= 0.4F + 0.6F * can;
    int body = style == PRIMARY ? Look.mix(Look.ACCENT, Look.ACCENT_SOFT, t) : style == QUIET ? Look.mix(Look.CLEAR, 0x14FFFFFF, t)
        : style == DANGEROUS ? Look.mix(0xFF3A1E24, 0xFF55272F, t) : Look.mix(0xFF1B1E25, 0xFF262A33, t);
    fill(x, y, bw, bh, 6, body);
    if (style == RAISED) outline(x, y, bw, bh, 6, Look.mix(0x1AFFFFFF, 0x38FFFFFF, t));
    else if (style == DANGEROUS) outline(x, y, bw, bh, 6, Look.mix(0x50F2848F, 0x90F2848F, t));
    int color = style == PRIMARY ? Look.INK : style == RAISED ? Look.TEXT : style == DANGEROUS ? 0xFFFFB3BB : Look.mix(Look.MUTED, Look.TEXT, t);
    float size = 11, room = bw - 10 - (icon == null ? 0 : 16);
    String shown = label.isEmpty() ? label : trim(label, room);
    float tw = shown.isEmpty() ? 0 : width(shown), all = tw + (icon == null ? 0 : size) + (icon == null || shown.isEmpty() ? 0 : 5);
    float left = x + (bw - all) / 2;
    if (icon != null) {
      icon(icon, left, y + (bh - size) / 2, size, color);
      left += size + 5;
    }
    if (!shown.isEmpty() && icon == null) centered(shown, x + bw / 2, y + bh / 2, 10, color);
    else if (!shown.isEmpty()) text(shown, left, y + bh / 2, color);
    fade = keep;
    return zone(id, x, y, bw, bh).enabled(enabled).click(() -> {
      Gfx.click();
      action.run();
    });
  }

  /**
   * Draw a square button with only an icon.
   *
   * @param on Whether it is a switch that is on.
   */
  public Zone iconButton(Object id, String icon, float x, float y, float size, boolean on, boolean enabled, Runnable action) {
    return iconButton(id, icon, x, y, size, on, enabled, Look.MUTED, action);
  }

  public Zone iconButton(Object id, String icon, float x, float y, float size, boolean on, boolean enabled, int color, Runnable action) {
    float t = enabled ? hot(id) : hot(id, false), lit = lit(id, on), can = ease(id, KNOB, enabled ? 1 : 0, Look.SWITCH);
    float in = Math.round(size * 0.62F), plate = Math.min(size, in + 5), edge = (size - plate) / 2;
    // the plate stays close to the icon, but the whole square takes the click
    fill(x + edge, y + edge, plate, plate, 5, Look.mix(Look.mix(Look.CLEAR, 0x14FFFFFF, t), 0xFF1C3458, lit));
    float keep = fade;
    fade *= 0.35F + 0.65F * can;
    icon(icon, x + (size - in) / 2, y + (size - in) / 2, in, Look.mix(Look.mix(color, Look.TEXT, t), 0xFFA9CEFF, lit));
    fade = keep;
    return zone(id, x, y, size, size).enabled(enabled).click(() -> {
      Gfx.click();
      action.run();
    });
  }

  public interface Pick {
    void at(int index);
  }

  /**
   * Draw choices side by side, with a plate that glides to the chosen one.
   *
   * @param chosen The chosen index, or -1 for none.
   */
  public void segments(Object id, String[] labels, int chosen, float x, float y, float sw, float sh, Pick pick) {
    segments(id, labels, chosen, null, x, y, sw, sh, pick);
  }

  /**
   * Draw choices side by side, of which some cannot be chosen.
   *
   * @param why Why each choice has no effect right now, or null if it has one. Can be null if all have.
   */
  public void segments(Object id, String[] labels, int chosen, String[] why, float x, float y, float sw, float sh, Pick pick) {
    float[] edges = cells(labels, sw);
    fill(x, y, sw, sh, 5, 0xFF0C0E12);
    outline(x, y, sw, sh, 5, 0xFF242932);
    float shown = lit(id, chosen >= 0);
    float at = ease(id, KNOB, Math.max(0, chosen), Look.GLIDE);
    int near = Math.min(labels.length - 1, (int) at), next = Math.min(labels.length - 1, near + 1);
    float from = edges[near] + (edges[next] - edges[near]) * (at - near), to = edges[near + 1] + (edges[next + 1] - edges[near + 1]) * (at - near);
    fill(x + from + 1.5F, y + 1.5F, to - from - 3, sh - 3, 4, Look.alpha(0xFF1C3458, shown));
    for (int i = 0; i < labels.length; i++) {
      final int index = i;
      Object part = key(id, i);
      float t = hot(part), on = lit(part, i == chosen);
      float cell = edges[i + 1] - edges[i];
      String no = why == null ? null : why[i];
      float can = ease(part, KNOB, no == null ? 1 : 0, Look.SWITCH), keep = fade;
      zone(part, x + edges[i], y, cell, sh).enabled(no == null).tip(no).click(() -> {
        Gfx.click();
        pick.at(index);
      });
      fade *= 0.35F + 0.65F * can;
      centered(trim(labels[i], cell - 4, 9.5F), x + edges[i] + cell / 2, y + sh / 2, 9.5F, Look.mix(Look.mix(Look.MUTED, Look.TEXT, t * can), 0xFFA9CEFF, on));
      fade = keep;
    }
  }

  /**
   * Returns where each choice starts.
   *
   * <p>They get equal shares, or equal space around the words if the longest would not fit its share.
   */
  private float[] cells(String[] labels, float room) {
    int count = labels.length;
    float[] edges = new float[count + 1];
    float widest = 0;
    for (int i = 0; i < count; i++) {
      float own = width(labels[i], 9.5F);
      widest = Math.max(widest, own);
      edges[i + 1] = edges[i] + own;
    }
    float words = edges[count];
    for (int i = 1; i <= count; i++)
      edges[i] = widest + 8 <= room / count ? room * i / count : words <= room ? edges[i] + (room - words) * i / count : edges[i] * room / words;
    return edges;
  }

  /**
   * Draw Sapphire's switch, where a gem rolls across the track.
   */
  public Zone toggle(Object id, float x, float y, boolean on, Runnable flip) {
    float tw = 25, th = 12;
    float from = ease(id, 1, on ? 1 : 0, 0.0001F);
    Eased e = eased.get(id);
    if (e.values.length < 6) e.values = java.util.Arrays.copyOf(e.values, 6);
    // channel 3 is the time of the roll, 4 is where it started and 5 is the last goal
    float goal = on ? 1 : 0;
    if ((e.known >> 5 & 1) == 0) {
      e.known |= 1 << 5;
      e.values[ROLL] = 1;
      e.values[4] = e.values[5] = goal;
    }
    float at = e.values[4] + (e.values[5] - e.values[4]) * (float) Motion.ease(e.values[ROLL], ROLL_CURVE);
    if (e.values[5] != goal) {
      e.values[4] = at;
      e.values[5] = goal;
      e.values[ROLL] = 0;
    }
    if (e.values[ROLL] < 1) {
      e.values[ROLL] = Math.min(1, e.values[ROLL] + dt / 0.36F);
      moving(0.05F);
    }
    float light = Math.max(0, Math.min(1, at)), t = hot(id);
    float height = 2 * Math.max(4, Math.round(th / px / 2)) * px, wide = 2 * Math.round(tw / px / 2) * px;
    float line = Math.max(1, Math.round(height / px / 13)) * px, side = 2 * Math.round(height / px * 0.235F) * px;
    float left = snap(x + tw) - wide, top = snap(y + (th - height) / 2);
    fill(left, top, wide, height, height * 0.3F, Look.mix(Look.mix(0xFF3A4353, 0xFF566176, t), Look.mix(0xFF2F5FB8, Look.ACCENT, t), light));
    fill(left + line, top + line, wide - 2 * line, height - 2 * line, height * 0.3F - line, Look.mix(0xFF0D1118, 0xFF132A57, light));
    int color = a(Look.mix(Look.mix(0xFF7F8A9E, 0xFFA3ADC0, t), Look.mix(0xFF6FA3FF, 0xFF9CC1FF, t), light));
    Soft.gem((left + height / 2 + (wide - height) * at) * k, (top + height / 2) * k, side / 2 * k, side * 0.2F * k, 135 * (at - 1), color, 1F / guiScale);
    return zone(id, x - 2, y - 2, tw + 4, th + 4).click(() -> {
      Gfx.click();
      flip.run();
    });
  }

  public interface Slide {
    void to(float fraction, boolean done);
  }

  public Zone slider(Object id, float x, float y, float sw, float fraction, Slide slide) {
    return slider(id, x, y, sw, fraction, null, slide);
  }

  /**
   * Draw a slider.
   *
   * @param colors What the track runs through from left to right, or null to fill it up to the value.
   */
  public Zone slider(Object id, float x, float y, float sw, float fraction, int[] colors, Slide slide) {
    fraction = Math.max(0, Math.min(1, fraction));
    boolean held = holding(id);
    if (held) set(id, KNOB, fraction);
    float at = held ? fraction : ease(id, KNOB, fraction, Look.SWITCH), grip = hot(id);
    float cy = snap(y);
    if (colors == null) fill(x, cy - 1.5F, sw, 3, 1.5F, 0x24FFFFFF);
    else {
      int parts = colors.length - 1;
      fill(x, cy - 1.5F, 6, 3, 1.5F, colors[0]);
      fill(x + sw - 6, cy - 1.5F, 6, 3, 1.5F, colors[parts]);
      beginShapes();
      for (int i = 0; i < parts; i++) {
        float from = Math.max(x + 1.5F, x + sw * i / parts), to = Math.min(x + sw - 1.5F, x + sw * (i + 1) / parts);
        quad(from, cy - 1.5F, colors[i], from, cy + 1.5F, colors[i], to, cy + 1.5F, colors[i + 1], to, cy - 1.5F, colors[i + 1]);
      }
      endShapes();
    }
    if (colors == null && at > 0.001F) fill(x, cy - 1.5F, Math.max(3, sw * at), 3, 1.5F, Look.ACCENT);
    fill(x + sw * at - 2.5F - grip / 2, cy - 4.5F - grip / 2, 5 + grip, 9 + grip, 2, -1);
    float left = x;
    return zone(id, x - 5, y - 8, sw + 10, 16).click(() -> slide.to(Math.max(0, Math.min(1, (mx - left) / sw)), true))
        .drag((dx, dy, done) -> slide.to(Math.max(0, Math.min(1, (dx - left) / sw)), done));
  }

  /**
   * Draw a button that shows a value and opens a list.
   */
  public Zone picker(Object id, String value, float x, float y, float bw, float bh, Runnable open) {
    return picker(id, value, 0, x, y, bw, bh, open);
  }

  /**
   * Draw a button that shows a value and opens a list.
   *
   * @param inset The room before the words for a picture drawn over it.
   */
  public Zone picker(Object id, String value, float inset, float x, float y, float bw, float bh, Runnable open) {
    float t = hot(id);
    fill(x, y, bw, bh, 5, Look.mix(0xFF1B1E25, 0xFF262A33, t));
    outline(x, y, bw, bh, 5, Look.mix(0x1AFFFFFF, 0x38FFFFFF, t));
    text(trim(value, bw - 24 - inset), x + 7 + inset, y + bh / 2, Look.mix(Look.SOFT, -1, t));
    icon("chevron-down", x + bw - 14, y + (bh - 9) / 2, 9, Look.mix(Look.DIM, Look.TEXT, t));
    return zone(id, x, y, bw, bh).click(() -> {
      Gfx.click();
      open.run();
    });
  }

  /**
   * Draw a thin progress bar.
   *
   * @param fraction The progress, or below 0 if it is unknown.
   */
  public void progress(Object id, float x, float y, float bw, float bh, float fraction) {
    fill(x, y, bw, bh, bh / 2, 0x24FFFFFF);
    if (fraction < 0) {
      moving(0.1F);
      float t = (float) ((now / 1.0e9) % 1.4 / 1.4), wide = bw * 0.3F, left = x - wide + (bw + wide) * t;
      float from = Math.max(x, left), to = Math.min(x + bw, left + wide);
      if (to > from) fill(from, y, to - from, bh, bh / 2, Look.ACCENT);
      return;
    }
    float at = ease(id, KNOB, Math.min(1, fraction), Look.GLIDE, 0);
    if (at > 0.002F) fill(x, y, Math.max(bh, bw * at), bh, bh / 2, Look.ACCENT);
  }

  public void tooltip() {
    Zone zone = held == null ? hovered : null;
    String tip = zone == null ? "" : zone.tip;
    Object id = tip.isEmpty() ? null : zone.id;
    if (id == null || !id.equals(tipFor)) {
      tipFor = id;
      tipAt = began;
    }
    if (id == null) return;
    float wait = (now - tipAt) / 1.0e9F - Look.TIP_DELAY, appear = Math.max(0, Math.min(1, wait / Look.TIP_FADE));
    if (appear < 1) moving(0.05F);
    if (appear <= 0) return;
    List<String> lines = wrap(tip, 190, 10);
    float keysWidth = zone.keys.isEmpty() ? 0 : width(zone.keys, 9) + 9, tw = 0;
    for (String line : lines) tw = Math.max(tw, width(line));
    if (keysWidth > 0) tw = Math.max(tw, width(lines.get(lines.size() - 1)) + 7 + keysWidth);
    float step = T.dense() ? 13.5F : 12, th = lines.size() * step + 8, x = Math.max(4, Math.min(mx + 12, w - tw - 16)), y = my + 14 + th > h - 4 ? my - th - 6 : my + 14;
    float keep = fade;
    fade = appear;
    fill(x, y, tw + 12, th, 5, 0xF50B0C10);
    outline(x, y, tw + 12, th, 5, 0x24FFFFFF);
    if (lines.size() == 1 && keysWidth == 0) centered(lines.get(0), x + 6 + tw / 2, y + 4 + step / 2, 10, Look.TEXT);
    else for (int i = 0; i < lines.size(); i++) text(lines.get(i), x + 6, y + 4 + (i + 0.5F) * step, Look.TEXT);
    if (keysWidth > 0) {
      float left = x + 6 + tw - keysWidth, cy = y + 4 + (lines.size() - 0.5F) * step;
      fill(left, cy - 5.5F, keysWidth, 11, 3, 0xFF262B34);
      centered(zone.keys, left + keysWidth / 2, cy, 9, Look.MUTED);
    }
    fade = keep;
  }
}
