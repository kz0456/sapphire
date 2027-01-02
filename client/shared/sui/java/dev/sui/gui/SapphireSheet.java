package dev.sui.gui;

import dev.sapphire.text.T;
import dev.sui.Sui;
import dev.sui.config.StylePresets;
import dev.sui.extra.Choices;
import dev.sui.extra.InputExtra;
import dev.sui.feature.colorgrading.ColorGradingModule;
import dev.sui.hud.AbstractHudModule;
import dev.sui.hud.Anchor;
import dev.sui.hud.Setting;
import dev.sui.sapphire.Gfx;
import dev.sui.sapphire.Soft;
import dev.sui.sapphire.Type;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/**
 * Draws the menu.
 *
 * <p>It is laid out in canvas units and drawn in GUI units. Text is rasterized at its final pixel size. Motion follows
 * {@code UiClock} so hover, toggle and page transitions can reverse without jumping.
 */
public final class SapphireSheet {
  static final float CANVAS_W = 720, CANVAS_H = 405, HEADER = 46, SIDE = 134, TILE_HEIGHT = 38, TILE_GAP = 6;

  /**
   * The margin inside the panel, which is the same on every page.
   */
  static final float MARGIN = 13;
  static final int COLUMNS = 2, ROW = 20, HEIGHT = 15;
  private static final String[] NAV = {"Mods", "Settings", "Wardrobe", "Clips"};
  private static final int CLIPS = 3;
  static final String[] MODULE_GROUPS = {"Popular", "HUD", "Visual", "Combat", "Movement", "Utility", "Other"};
  private static final String SORT = "A-Z";
  private static final int NICHE = MODULE_GROUPS.length - 1;
  private static final java.util.Set<String> NICHE_MODULES = new java.util.HashSet<>(java.util.Arrays.asList(
      "Cooldowns", "FPS Profiler", "Hide Blocks", "Keybinds", "Media player", "Nametags (server)", "Resource packs",
      "Screenshot Message Enhancer", "Staff Mode", "Staff nametags (server)", "Team HUD"));
  private static final ResourceLocation LOGO = new ResourceLocation("sapphire", "ui/logo.png");

  /**
   * The Settings tabs in the order they are shown, as indices into {@link ModuleMenu#SETTINGS_TABS}.
   */
  private static final int[] TAB_ORDER = {3, 0, 2, 4};
  private static final int CLEAR = 0x00FFFFFF, DANGER = 0xFFF2848F, HEADING = 0xFF97A2B5;

  private final ModuleMenu menu;
  private float k = 1, px = 1, w, h;
  private int scale = 1;
  private float panelX, panelY, panelW, panelH, contentX, contentY, fullW;
  private boolean profilesOpen, manageFromMods;
  private long profilesAt;
  private int category;
  private float contentHeight;
  private float moduleScroll, moduleTarget, moduleMax, rowScroll, rowTarget, rowMax, railScroll, railTarget, railMax;
  private float moduleTop, moduleHeight, rowsX, rowsW, rowTop, rowHeight;
  private boolean alphabetical;
  private String lastQuery = "", modsQuery = "", hint = "";
  private Row dragRow;
  private float dragX, dragW;
  private final List<Placed> placed = new ArrayList<>();

  /**
   * The scrollbars drawn this frame (1 for the grid, 2 for the rows, 3 for the rail).
   *
   * <p>Each has the x, y, width and height that can be clicked, the height of the thumb and the scroll range.
   */
  private final float[][] bars = new float[4][];
  private int barDrag;
  private float barGrab;

  /**
   * The inline value box in canvas units, while a number, text or color is being typed.
   */
  private final float[] editBox = new float[4];

  SapphireSheet(ModuleMenu menu) {
    this.menu = menu;
  }

  /**
   * The durations in seconds of the panel's entry and exit, a page change, one tile's entry, the delay between tiles,
   * and the rest.
   */
  static final float OPEN = 0.26F, CLOSE = 0.12F, PAGE = 0.2F, TILE_IN = 0.24F, STAGGER = 0.014F, HOVER = 0.26F, HOVER_OUT = 0.26F, UNFOLD = 0.1F, SWITCH = 0.14F,
      GLIDE = 0.22F, TIP_DELAY = 0.4F, TIP_FADE = 0.12F, POP = 0.14F, CONFIRM = 3F;
  private long now, frameAt, openedAt, closingAt, pageAt, gridAt, tipAt, foldAt, modalAt, confirmAt;
  private boolean itemsOpen;

  /**
   * The seconds since the last frame, and the opacity every helper multiplies its color by.
   */
  private float dt, fade = 1;
  private Runnable afterClose;
  private String tipShown = "", confirmKey = "";
  private int pageDir = 1, pageTab = -1;

  /**
   * Whether the panel came from the hub or the HUD editor (whose shade is already on screen), and whether it returns to
   * one.
   */
  private boolean paged, overlayIn, selfOpened, modalWas;
  private ModuleMenu.View pageView;
  private ModuleMenu.Card pageCard;
  private final java.util.Map<Object, float[]> hovers = new java.util.HashMap<>(), switches = new java.util.HashMap<>(),
      glides = new java.util.HashMap<>();

  private long beatAt, beatBefore, began;

  /**
   * Updates the clock. Called once for every frame the menu draws, whatever is on screen.
   *
   * <p>Motion that a click or key starts is timed from the frame before the one that first shows it, as what started it
   * happened in between. Its first frame is then already under way, exactly like the eased values, instead of spending
   * a frame at its start.
   */
  void beat() {
    beatBefore = beatAt;
    beatAt = UiClock.nanos();
  }

  /**
   * Returns a value that closes 99% of the gap to its target in {@code seconds}. It starts on the target the first
   * time.
   */
  private float ease(java.util.Map<Object, float[]> map, Object key, float target, float seconds) {
    float[] value = map.get(key);
    if (value == null) {
      if (map.size() > 600) map.clear();
      map.put(key, new float[] {target});
      return target;
    }
    value[0] = approach(value[0], target, seconds);
    return value[0];
  }

  private float approach(float value, float target, float seconds) {
    return approach(value, target, seconds, dt);
  }

  /**
   * Advances an exponential glide by one frame. This is independent of the frame rate, and can reverse from wherever it
   * is.
   */
  static float approach(float value, float target, float seconds, float dt) {
    float gap = target - value;
    if (Math.abs(gap) < 0.004F) return target;
    return value + gap * (1 - (float) Math.exp(-dt * 4.6F / seconds));
  }

  /**
   * Returns the progress from 0 to 1 over {@code seconds} since {@code start}. This is 1 when nothing was started.
   */
  static float since(long start, long now, float seconds) {
    return start == 0 ? 1 : Math.max(0, Math.min(1, (now - start) / 1.0e9F / seconds));
  }

  /**
   * A cubic ease-out, with a fast arrival, a slow settle and no overshoot.
   */
  static float settle(float t) {
    t = 1 - Math.max(0, Math.min(1, t));
    return 1 - t * t * t;
  }

  /**
   * Returns the hover opacity, which fades in and out softly as a quick fade reads as a pop.
   */
  private float hot(Object key, boolean hover) {
    return ease(hovers, key, hover ? 1 : 0, hover ? HOVER : HOVER_OUT);
  }

  private float lit(Object key, boolean on) {
    return ease(switches, key, on ? 1 : 0, SWITCH);
  }

  private float glide(Object key, float target) {
    return ease(glides, key, target, GLIDE);
  }

  private static Object key(Object a, Object b) {
    return java.util.Arrays.asList(a, b);
  }

  private int a(int argb) {
    if (fade >= 0.999F) return argb;
    return Math.round((argb >>> 24) * Math.max(0, fade)) << 24 | argb & 0xFFFFFF;
  }

  static int mix(int from, int to, float t) {
    if (t <= 0) return from;
    if (t >= 1) return to;
    // a clear end has no color of its own. fading a dark plate in from "clear white" flashed light on the way.
    if (from >>> 24 == 0) from = to & 0xFFFFFF;
    else if (to >>> 24 == 0) to = from & 0xFFFFFF;
    int out = 0;
    for (int shift = 0; shift <= 24; shift += 8) {
      int f = from >>> shift & 255, s = to >>> shift & 255;
      out |= Math.round(f + (s - f) * t) << shift;
    }
    return out;
  }

  /**
   * Rounds canvas units to whole device pixels, so text that moves stays sharp.
   */
  private float snap(float units) {
    return Math.round(units / px) * px;
  }

  private static boolean sheetView(ModuleMenu.View view) {
    return view != null && view != ModuleMenu.View.HUB && view != ModuleMenu.View.HUD;
  }

  /**
   * Invoked when the menu moved between its views. The panel enters when it comes from the hub or the editor.
   */
  void viewChanged(ModuleMenu.View from, ModuleMenu.View to) {
    boolean was = sheetView(from), is = sheetView(to);
    if (!is) cameFrom = null;
    if (is && !was) {
      openedAt = closingAt = pageAt = frameAt = 0;
      afterClose = null;
      paged = false;
      overlayIn = from != null;
      dragRow = null;
      barDrag = 0;
      tipShown = "";
      profilesOpen = manageFromMods = false;
    }
  }

  /**
   * Where the panel of the Clips screens was when this one takes its place. The panel moves here from there.
   */
  private float[] cameFrom;

  void comeFrom(float[] panel) {
    cameFrom = panel;
  }

  /**
   * Returns the panel's position for the screen that follows, or null when it is not what shows.
   */
  float[] place() {
    return sheetView(menu.view) && frameAt != 0 && closingAt == 0 ? new float[] {panelX, panelY, panelW, panelH} : null;
  }

  /**
   * The edges of the panel while it opens and closes.
   */
  private final Swell swell = new Swell(22.4);

  /**
   * Whether the panel only fades in, as the logo did not fly here.
   */
  private boolean plain;

  /**
   * Returns a box of canvas units as its left, top, right and bottom edge in device pixels.
   */
  private double[] pixels(float x, float y, float bw, float bh) {
    double unit = 1 / px;
    return new double[] {x * unit, y * unit, (x + bw) * unit, (y + bh) * unit};
  }

  /**
   * Tell the logo where its place in the header is.
   *
   * @return Whether it rests there.
   */
  private boolean emblem() {
    double unit = 1 / px;
    return Emblem.at("sheet", Emblem.Kind.LOGO, (panelX + 22) * unit, (panelY + HEADER / 2) * unit, 18 * unit, false);
  }

  /**
   * Runs an action once the panel has faded out, or immediately when the panel is not on screen.
   */
  void closeThen(Runnable then) {
    if (!sheetView(menu.view) || frameAt == 0) {
      then.run();
      return;
    }
    if (closingAt != 0) return;
    closingAt = UiClock.nanos();
    afterClose = then;
    Minecraft mc = Minecraft.getMinecraft();
    swell.close(mc.displayWidth / 2.0, mc.displayHeight / 2.0);
  }

  boolean closing() {
    return closingAt != 0;
  }

  /**
   * Whether the first click on a destructive button was made less than three seconds ago.
   */
  private boolean armed(String key) {
    return key.equals(confirmKey) && since(confirmAt, now, CONFIRM) < 1;
  }

  /**
   * Handles a click on a destructive button. The first click arms it, and the second within three seconds goes through.
   */
  private boolean confirm(String key) {
    long at = UiClock.nanos();
    if (key.equals(confirmKey) && since(confirmAt, at, CONFIRM) < 1) {
      confirmKey = "";
      return true;
    }
    confirmKey = key;
    confirmAt = at;
    return false;
  }

  void layout(int guiWidth, int guiHeight) {
    Minecraft mc = Minecraft.getMinecraft();
    float unit = Math.min(mc.displayWidth / CANVAS_W, mc.displayHeight / CANVAS_H);
    if (unit <= 0) unit = 1;
    unit = Math.min(unit * 1.04F, Math.max(T.dense() ? 1.5F : 1, unit * 0.70F));
    scale = Gfx.guiScale();
    k = unit / scale;
    px = 1 / unit;
    w = guiWidth / k;
    h = guiHeight / k;
    panelW = Math.min(616, w - 24);
    panelH = Math.min(360, h - 24);
    // centered on the device pixel grid
    panelX = Math.round((w - panelW) / 2 * unit) / unit;
    panelY = Math.round((h - panelH) / 2 * unit) / unit;
    contentX = panelX + MARGIN;
    contentY = panelY + HEADER;
    fullW = panelX + panelW - MARGIN - contentX;
  }

  private boolean details() {
    return menu.selected != null;
  }

  private String query() {
    return menu.search == null ? "" : menu.search.getText().trim().toLowerCase(Locale.ROOT);
  }

  private void clearSearch() {
    if (menu.search == null) return;
    menu.search.setText("");
    menu.search.setFocused(false);
  }

  private void rect(float x, float y, float rw, float rh, int argb) {
    argb = a(argb);
    if (argb >>> 24 != 0) Soft.rect(x * k, y * k, rw * k, rh * k, argb);
  }

  private void outline(float x, float y, float rw, float rh, float r, int argb) {
    argb = a(argb);
    if (argb >>> 24 != 0) Soft.line(x * k, y * k, rw * k, rh * k, r * k, argb, devicePx());
  }

  /**
   * Returns how far an outline reaches beyond its box, in canvas units.
   *
   * <p>This is half a GUI unit, plus the fringe from its antialiasing. A list of outlined boxes is clipped this much wider.
   */
  private float fringe() {
    return (scale + 1) * px / 2;
  }

  /**
   * Returns the size of one device pixel in GUI units.
   */
  private float devicePx() {
    return 1F / scale;
  }

  private void fill(float x, float y, float rw, float rh, float r, int argb) {
    argb = a(argb);
    if (argb >>> 24 != 0) Soft.rounded(x * k, y * k, rw * k, rh * k, r * k, argb, devicePx());
  }

  /**
   * Returns the color text is drawn in, or 0 when it has faded too far to draw. The game treats a near-zero alpha as
   * solid.
   */
  private int ink(int color) {
    color = a(color);
    return color >>> 24 < 6 ? 0 : color;
  }

  /**
   * Returns a readable size for Japanese, Korean and Chinese letters, which blur when they are as small as the smallest
   * Latin text.
   */
  private static float legible(float size) {
    return size < 0.95F && T.dense() ? 0.95F : size;
  }

  private void text(String s, float x, float y, int color) {
    if ((color = ink(color)) != 0) Type.text(s, x * k, y * k, 10 * k, color);
  }

  private void text(String s, float x, float y, float size, int color) {
    size = legible(size);
    if ((color = ink(color)) != 0) Type.text(s, x * k, y * k, 10 * size * k, color);
  }

  private void centered(String s, float x, float y, float bw, float bh, int color) {
    if ((color = ink(color)) != 0) Type.label(s, (x + bw / 2) * k, (y + bh / 2) * k, 10 * k, color);
  }

  /**
   * Draw text from {@code x} with its capitals centered on {@code cy}.
   */
  private void left(String s, float x, float cy, int color) {
    if ((color = ink(color)) != 0) Type.left(s, x * k, cy * k, 10 * k, color);
  }

  private void vertex(float x, float y, int argb) {
    Gfx.vertex(x * k, y * k, (argb >> 16 & 255) / 255F, (argb >> 8 & 255) / 255F, (argb & 255) / 255F, (argb >>> 24) / 255F);
  }

  /**
   * Draw a box shaded from {@code first} at the top to {@code second} at the bottom.
   */
  private void shade(float x, float y, float rw, float rh, int first, int second) {
    first = a(first);
    second = a(second);
    Gfx.beginColor();
    vertex(x, y + rh, second);
    vertex(x + rw, y + rh, second);
    vertex(x + rw, y, first);
    vertex(x, y, first);
    Gfx.endColor();
  }

  /**
   * Draw a bar that runs through {@code colors} from left to right.
   */
  private void spectrum(float x, float y, float rw, float rh, int[] colors) {
    Gfx.beginColor();
    float step = rw / (colors.length - 1);
    for (int i = 0; i < colors.length - 1; i++) {
      int first = a(colors[i]), second = a(colors[i + 1]);
      vertex(x + i * step, y + rh, first);
      vertex(x + (i + 1) * step, y + rh, second);
      vertex(x + (i + 1) * step, y, second);
      vertex(x + i * step, y, first);
    }
    Gfx.endColor();
  }

  /**
   * Fade the top and bottom edges of a scrolled list into the panel wherever it continues.
   */
  private void edges(float x, float y, float rw, float rh, float scroll, float max) {
    float top = Math.min(1, scroll / 12), bottom = Math.min(1, (max - scroll) / 12);
    if (top > 0.01F) shade(x, y, rw, 12, mix(0x000B0C10, 0xF20B0C10, top), 0x000B0C10);
    if (bottom > 0.01F) shade(x, y + rh - 12, rw, 12, 0x000B0C10, mix(0x000B0C10, 0xF20B0C10, bottom));
  }

  private float width(String s) {
    return Type.width(s, 10 * k) / k;
  }

  private float width(String s, float size) {
    size = legible(size);
    return Type.width(s, 10 * size * k) / k;
  }

  private void glyph(String icon, float x, float y, float size, int color) {
    if ((color = a(color)) >>> 24 != 0) Glyphs.draw(icon, x * k, y * k, size * k, color, scale);
  }

  private void moduleGlyph(String name, float x, float y, float size, int color) {
    if ((color = a(color)) >>> 24 != 0) Glyphs.module(name, x * k, y * k, size * k, color, scale);
  }

  private static boolean inside(float x, float y, float bw, float bh, float mx, float my) {
    return mx >= x && my >= y && mx <= x + bw && my <= y + bh;
  }

  private static boolean over(float[] a, float mx, float my) {
    return inside(a[0], a[1], a[2], a[3], mx, my);
  }

  private final float[][] clips = new float[6][];
  private int clipDepth;

  /**
   * How far below its place the panel is drawn this frame, for opening and closing.
   */
  private float originY;

  /**
   * Clip to a box in canvas units, rounded to whole device pixels and limited to the current clip.
   */
  private void clip(float x, float y, float cw, float ch) {
    y += originY;
    float x2 = x + cw, y2 = y + ch;
    if (clipDepth > 0) {
      float[] outer = clips[clipDepth - 1];
      x = Math.max(x, outer[0]);
      y = Math.max(y, outer[1]);
      x2 = Math.min(x2, outer[2]);
      y2 = Math.min(y2, outer[3]);
    }
    float[] box = {x, y, Math.max(x, x2), Math.max(y, y2)};
    if (clipDepth < clips.length) clips[clipDepth] = box;
    clipDepth++;
    applyClip(box);
  }

  private void applyClip(float[] box) {
    float unit = k * scale;
    int left = Math.round(box[0] * unit), top = Math.round(box[1] * unit);
    UiWidgets.clipDevice(left, top, Math.round(box[2] * unit) - left, Math.round(box[3] * unit) - top);
  }

  private void unclip() {
    clipDepth = Math.max(0, clipDepth - 1);
    if (clipDepth > 0 && clipDepth <= clips.length) applyClip(clips[clipDepth - 1]);
    else UiWidgets.endClip();
  }

  private String trim(String s, float room) {
    s = T.t(s);
    if (width(s) <= room) return s;
    String out = s;
    while (out.length() > 1 && width(out + "...") > room) out = out.substring(0, out.length() - 1);
    return out.trim() + "...";
  }

  private void panel(float x, float y, float pw, float ph) {
    fill(x, y, pw, ph, 12, 0xFF111419);
    fill(x, y, pw, HEADER, 12, 0xFF0D1015);
    rect(x, y + HEADER - 12, pw, 12, 0xFF0D1015);
    outline(x, y, pw, ph, 12, 0xFF303640);
  }

  /**
   * How many seconds the gem of a switch takes to roll across.
   */
  private static final float ROLL = 0.36F;
  private static final double[] ROLL_CURVE = {0.3, 1.25, 0.5, 1};
  private final java.util.Map<Object, Roll> rolls = new java.util.HashMap<>();

  private static final class Roll {
    float from, to;
    long at;
  }

  /**
   * Returns where the gem of a switch is, from 0 for off to 1 for on, and slightly beyond while it settles.
   */
  private float rolled(Object id, boolean on) {
    Roll roll = rolls.get(id);
    float goal = on ? 1 : 0;
    if (roll == null) {
      if (rolls.size() > 600) rolls.clear();
      rolls.put(id, roll = new Roll());
      roll.from = roll.to = goal;
    }
    float at = roll.from + (roll.to - roll.from) * (float) dev.sui.sapphire.Motion.ease(since(roll.at, now, ROLL), ROLL_CURVE);
    if (roll.to != goal) {
      roll.from = at;
      roll.to = goal;
      roll.at = now;
    }
    return at;
  }

  /**
   * Draw Sapphire's switch, where a gray square rolls across the track and lands on its tip as a lit gem.
   *
   * <p>It is laid out in whole device pixels with one size of gem, so the gaps around it are even in both states.
   */
  private void toggle(float x, float y, float tw, float th, Object id, boolean on, boolean hover) {
    float at = rolled(id, on), light = Math.max(0, Math.min(1, at)), t = hot(key(id, "switch"), hover);
    float height = 2 * Math.max(4, Math.round(th / px / 2)) * px, wide = 2 * Math.round(tw / px / 2) * px;
    float line = Math.max(1, Math.round(height / px / 13)) * px, side = 2 * Math.round(height / px * 0.235F) * px;
    x = snap(x + tw) - wide;
    y = snap(y + (th - height) / 2);
    fill(x, y, wide, height, height * 0.3F, mix(mix(0xFF3A4353, 0xFF566176, t), mix(0xFF2F5FB8, 0xFF4F8DFF, t), light));
    fill(x + line, y + line, wide - 2 * line, height - 2 * line, height * 0.3F - line, mix(0xFF0D1118, 0xFF132A57, light));
    int color = a(mix(mix(0xFF7F8A9E, 0xFFA3ADC0, t), mix(0xFF6FA3FF, 0xFF9CC1FF, t), light));
    Soft.gem((x + height / 2 + (wide - height) * at) * k, (y + height / 2) * k, side / 2 * k, side * 0.2F * k, 135 * (at - 1), color, devicePx());
  }

  private float chipWidth(String s) {
    return (float) Math.ceil(width(s, 1.1F)) + 14;
  }

  /**
   * Draw a button.
   *
   * <p>The style is 0 for raised, 1 for quiet or 2 for accent.
   */
  private void button(String s, String icon, float x, float y, float bw, float bh, Object id, boolean hover, int style) {
    float t = hot(id, hover);
    fill(x, y, bw, bh, 6, style == 2 ? mix(0xFF4F8DFF, 0xFF8DB8FF, t) : style == 1 ? mix(CLEAR, 0x14FFFFFF, t) : mix(0xFF1B1E25, 0xFF262A33, t));
    if (style != 2) outline(x, y, bw, bh, 6, mix(0x1AFFFFFF, 0x38FFFFFF, t));
    int color = style == 2 ? 0xFF08090C : style == 0 ? 0xFFF2F4F8 : mix(0xFFA8AEBB, 0xFFF2F4F8, t);
    float tw = width(s), iconSize = icon == null ? 0 : 10, gap = icon == null || s.isEmpty() ? 0 : 5;
    float left = x + (bw - tw - iconSize - gap) / 2;
    if (icon != null) glyph(icon, left, y + (bh - iconSize) / 2, iconSize, color);
    if (!s.isEmpty()) centered(s, left + iconSize + gap, y, tw, bh, color);
  }

  private void smallButton(String s, float x, float y, float bw, float bh, boolean active, Object id, float mx, float my) {
    smallButton(s, x, y, bw, bh, active, id, mx, my, false);
  }

  /**
   * Draw a small button.
   *
   * @param warn Whether the value is red, which marks a key that something else uses too.
   */
  private void smallButton(String s, float x, float y, float bw, float bh, boolean active, Object id, float mx, float my, boolean warn) {
    float t = hot(id, inside(x, y, bw, bh, mx, my)), on = lit(id, active);
    fill(x, y, bw, bh, 4, mix(mix(0xFF1B1E25, 0xFF262A33, t), 0xFF1A2B4A, on));
    outline(x, y, bw, bh, 4, mix(mix(0x1AFFFFFF, 0x38FFFFFF, t), 0xFF4F8DFF, on));
    centered(s, x, y, bw, bh, warn && on < 0.5F ? 0xFFF2848F : mix(0xFFDDE1E8, 0xFFFFFFFF, Math.max(t, on)));
  }

  /**
   * Draw the text, selection and caret of a field from {@code x} with its capitals centered on {@code cy}, scrolled to
   * keep the caret inside {@code room}.
   *
   * <p>The vanilla field only handles the typing.
   */
  private void input(GuiTextField field, float x, float cy, float room, String placeholder) {
    String typed = field.getText();
    boolean focused = field.isFocused();
    if (typed.isEmpty() && !focused) {
      if (room > 24) left(trim(placeholder, room), x, cy, 0xFFA3ACC0);
      return;
    }
    int cursor = Math.max(0, Math.min(typed.length(), field.getCursorPosition()));
    int start = 0, end = typed.length();
    while (start < cursor && width(typed.substring(start, cursor)) > room - 2) start++;
    while (end > cursor && width(typed.substring(start, end)) > room) end--;
    int other = Math.max(0, Math.min(typed.length(), field.getSelectionEnd()));
    if (focused && other != cursor) {
      int from = Math.max(start, Math.min(cursor, other)), to = Math.min(end, Math.max(cursor, other));
      if (to > from) rect(x + width(typed.substring(start, from)), cy - 6, width(typed.substring(from, to)), 12, 0x664F8DFF);
    }
    left(typed.substring(start, end), x, cy, 0xFFF2F4F8);
    if (focused && now / 530_000_000L % 2 == 0)
      rect(snap(x + width(typed.substring(start, cursor)) + 0.5F), cy - 6, Math.max(px, 0.75F), 12, 0xFFF2F4F8);
  }

  /**
   * Draw the thumb of a scrollbar at {@code x}.
   *
   * <p>It grows when hovered and can be dragged, see {@link #bars}.
   */
  private void scrollbar(int id, float x, float y, float sh, float scroll, float max, float content, float mx, float my) {
    if (max <= 0 || content <= 0) return;
    float thumb = Math.max(14, sh * sh / content), top = y + scroll / max * (sh - thumb);
    float t = hot(key("bar", id), barDrag == id || barDrag == 0 && inside(x - 4, y, 9, sh, mx, my));
    fill(x - t, top, 2 + t, thumb, 1 + t / 2, mix(0x38FFFFFF, 0x8CFFFFFF, t));
    bars[id] = new float[] {x - 4, y, 9, sh, thumb, max};
  }

  void draw(int guiX, int guiY) {
    if (hiddenExtra(menu.selected)) back();
    SapphireCosmetics.prepare();
    layout(menu.width, menu.height);
    now = UiClock.nanos();
    dt = frameAt == 0 ? 0 : Math.max(0, Math.min(0.1F, (now - frameAt) / 1.0e9F));
    frameAt = now;
    // go back 50 ms at most, so the motion still plays after a stall instead of being skipped
    began = now - (beatBefore == 0 ? 0 : Math.max(0, Math.min(50_000_000L, now - beatBefore)));
    if (closingAt != 0 && since(closingAt, now, CLOSE) >= 1) {
      Runnable then = afterClose;
      afterClose = null;
      closingAt = openedAt = frameAt = 0;
      paged = false;
      if (then != null) then.run();
      cameFrom = null;
      if (!sheetView(menu.view) || Minecraft.getMinecraft().currentScreen != menu) return;
      layout(menu.width, menu.height);
      frameAt = now;
    }
    Minecraft mc = Minecraft.getMinecraft();
    double[] whole = pixels(panelX, panelY, panelW, panelH);
    if (closingAt != 0) Emblem.at("game", Emblem.Kind.NONE, mc.displayWidth / 2.0, mc.displayHeight / 2.0, 0, false);
    else if (openedAt == 0 || ScreenFade.running()) emblem();
    if (openedAt == 0) {
      openedAt = began;
      plain = cameFrom == null && !Emblem.flying();
      if (plain) {
        swell.rest();
        // the last screen melts away over the panel, so that is already there
        if (ScreenFade.running()) openedAt -= 2_000_000_000L;
      } else if (cameFrom == null) swell.open(whole, 1 / px / 1.867);
      else swell.follow(pixels(cameFrom[0], cameFrom[1], cameFrom[2], cameFrom[3]), whole, 1 / px / 1.867);
    }
    float mx = guiX / k, my = guiY / k;
    boolean modal = menu.profileField != null;
    if (menu.view != ModuleMenu.View.CARDS || menu.search != null && menu.search.isFocused()) profilesOpen = false;
    float pointerX = mx, pointerY = my;
    boolean popup = profilesOpen || menu.paletteTarget != null || menu.editField != null || modal || closingAt != 0;
    if (popup) mx = my = -1000;
    if (modal && !modalWas) modalAt = began;
    modalWas = modal;
    int raw = menu.takeWheel();
    int steps = Math.max(-4, Math.min(4, raw / 120));
    int wheel = popup ? 0 : steps;
    placed.clear();
    hint = "";
    java.util.Arrays.fill(bars, null);
    if (barDrag != 0 || dragRow != null || dragging) wheel = 0;

    float open = settle(since(openedAt, now, OPEN)), leave = closingAt == 0 ? 0 : since(closingAt, now, CLOSE);
    float shown = open * (1 - leave);
    // the shade behind the panel. when the panel comes from the hub, the hub's shade is the starting point
    int full = Math.round(glide("dim", coloring() ? 0x38 : 0xA8)), base = leave == 0 && overlayIn ? Math.min(full, 0x30) : 0;
    if (cameFrom != null && !swell.moving()) cameFrom = null;
    float[] from = cameFrom;
    Soft.rect(0, 0, w * k, h * k, Math.round(base + (full - base) * (from == null ? shown : 1 - leave)) << 24 | 0x08090C);
    // the last screen stays behind a panel that swells out of the logo
    boolean shaped = swell.shaped();
    if (shaped) shaped = ScreenFade.behindPanel(menu);
    float solid = (from == null ? plain ? open : swell.shown() : 1) * (1 - leave);
    if (from == null) shown = solid;
    fade = solid;
    Gfx.push();
    Gfx.translate(0, originY * k);
    ColorGradingModule.menuPanel(true);
    try {
      double[] edges = swell.edges(whole);
      float[] at = {panelX, panelY, panelW, panelH};
      if (swell.moving()) {
        // it may bounce past its place, and what it has not reached yet is cut off below
        at[0] = (float) edges[0] * px;
        at[1] = (float) edges[1] * px;
        at[2] = (float) edges[2] * px;
        at[3] = (float) edges[3] * px;
        if (shaped) {
          at[0] = Math.min(at[0], panelX);
          at[1] = Math.min(at[1], panelY);
          at[2] = Math.max(at[2], panelX + panelW);
          at[3] = Math.max(at[3], panelY + panelH);
        }
        for (int i = 0; i < 4; i++) at[i] = snap(at[i]) - (i > 1 ? at[i - 2] : 0);
      }
      panel(at[0], at[1], at[2], at[3]);
      rect(at[0] + 1, at[1] + HEADER - 1, at[2] - 2, 1, 0xFF262B33);
      if (from != null) shown *= ScreenFade.within(menu, Swell.shared(edges, pixels(from[0], from[1], from[2], from[3])));
      fade = shown;
      turnPage();
      header(mx, my);
      float arrive = pageAt == 0 ? 1 : settle(since(pageAt, now, PAGE));
      float slide = snap((1 - arrive) * 10 * pageDir);
      fade = shown * arrive;
      Gfx.push();
      Gfx.translate(slide * k, 0);
      try {
        if (details()) detailsPage(mx, my, wheel);
        else if (menu.view == ModuleMenu.View.SETTINGS) settingsPage(mx, my, wheel);
        else if (menu.view == ModuleMenu.View.PROFILES) profilesPage(mx, my, wheel);
        else if (menu.view == ModuleMenu.View.COSMETICS) wardrobePage(mx, my, wheel);
        else modsPage(mx, my, wheel);
      } finally {
        Gfx.pop();
        while (clipDepth > 0) unclip();
      }
      fade = shown;
      if (profilesOpen) {
        fade *= settle(since(profilesAt, now, POP));
        rail(pointerX, pointerY, steps);
        fade = shown;
      }
      if (menu.editField != null) valueBox();
      if (menu.paletteTarget != null) palette(guiX / k, guiY / k);
      tooltip(popup && !profilesOpen ? "" : hint, pointerX, pointerY);
      if (modal) modal(guiX / k, guiY / k);
      if (shaped) swell.trim(edges, 0x303640, solid);
      if (swell.moving()) swell.light(edges);
      keepColors(solid);
    } finally {
      ColorGradingModule.menuPanel(false);
      Gfx.pop();
      originY = 0;
      fade = 1;
      clipDepth = 0;
      UiWidgets.endClip();
    }
  }

  /**
   * Whether the Color Grading page is open, where the game stays visible behind the panel to judge the colors.
   */
  private boolean coloring() {
    return menu.selected != null && menu.selected.nativeModule instanceof ColorGradingModule;
  }

  /**
   * Tell the renderer where the panel is as a share of the window.
   *
   * <p>Color Grading changes the whole picture, and this keeps the menu readable at any setting.
   */
  private void keepColors(float shown) {
    if (!dev.sui.feature.Features.on(ColorGradingModule.class)) return;
    Minecraft mc = Minecraft.getMinecraft();
    float unit = k * scale;
    System.setProperty("sapphire.colorsMenu", panelW * unit / mc.displayWidth + "," + panelH * unit / mc.displayHeight + "," + shown);
  }

  /**
   * Returns the position of a page from left to right.
   *
   * <p>A page slides in from the side it is on.
   */
  private static float place(ModuleMenu.View view, ModuleMenu.Card card, int tab) {
    if (card != null) return 0.5F;
    if (view == ModuleMenu.View.SETTINGS) {
      for (int i = 0; i < TAB_ORDER.length; i++) if (TAB_ORDER[i] == tab) return 1 + i * 0.1F;
      return 1;
    }
    return view == ModuleMenu.View.COSMETICS ? 2 : view == ModuleMenu.View.PROFILES ? 3 : 0;
  }

  /**
   * Detect a change of the page or tab and start its animation.
   */
  private void turnPage() {
    ModuleMenu.View view = menu.view;
    ModuleMenu.Card card = menu.selected;
    if (card != pageCard) itemsOpen = false;
    int tab = view == ModuleMenu.View.SETTINGS && card == null ? menu.settingsTab : -1;
    if (!paged) {
      paged = true;
      pageAt = 0;
      // the cards are already there when the panel swells over them
      gridAt = began - (swell.moving() || plain ? 1_000_000_000L : 0);
      if (card != null && !selfOpened) clearSearch();
    } else if (view != pageView || card != pageCard || tab != pageTab) {
      pageDir = place(view, card, tab) >= place(pageView, pageCard, pageTab) ? 1 : -1;
      pageAt = gridAt = began;
      rowScroll = rowTarget = 0;
      dragRow = null;
      barDrag = 0;
      controls = null;
      confirmKey = "";
      // what was typed on the Mods page must not filter a module's page opened from the HUD editor
      if (card != null && !selfOpened) clearSearch();
    }
    selfOpened = false;
    pageView = view;
    pageCard = card;
    pageTab = tab;
  }

  private float[] nav(int index) {
    float x = panelX + 43;
    for (int i = 0; i < index; i++) x += navWidth(i) + 2;
    return new float[] {x, panelY + 11, navWidth(index), 24};
  }

  private float navWidth(int index) {
    return (float) Math.ceil(width("§l" + NAV[index], 1.1F)) + 16;
  }

  /**
   * Returns the number of tabs.
   *
   * <p>Clips is only shown if its mod is installed.
   */
  private static int navCount() {
    return dev.sui.feature.clips.ClipsModule.available() ? NAV.length : CLIPS;
  }

  /**
   * Draw the highlight behind a tab, chip or button.
   *
   * <p>It is closer to the text than the area that takes the click.
   */
  private void plate(float[] box, int color) {
    fill(box[0], box[1] + 2, box[2], box[3] - 4, 5, color);
  }

  /**
   * Draw three small ticks off the last letter of a tab that was never opened.
   *
   * <p>They grow out once as the menu opens.
   */
  private void newTicks(int index, float shown) {
    if (shown <= 0.01F) return;
    float[] tab = nav(index);
    dev.sui.font.SapphireFontRenderer font = Type.font("§l" + NAV[index], 11 * k);
    // the fan opens around the top right corner of the last letter, which is small ("s"), tall or square
    String label = T.t(NAV[index]);
    float[] corner = font.lastCorner(label);
    float capitals = font.capHeight() / k;
    float x = snap(tab[0] + tab[2] / 2 - font.inkMiddle(label) / k) + corner[0] / k - capitals * 0.16F;
    float y = tab[1] + tab[3] / 2 - corner[1] / k + capitals * 0.14F;
    int color = a(mix(0x006CA2FF, 0xFF6CA2FF, shown));
    for (int i = 0; i < 3; i++) {
      float grown = glide(Math.max(0, Math.min(1, ((now - openedAt) / 1.0E9F - 0.16F - i * 0.05F) / 0.22F)));
      if (grown <= 0) continue;
      double angle = Math.toRadians(80 - 35 * i);
      float dx = (float) Math.cos(angle), dy = (float) -Math.sin(angle);
      float from = capitals * 0.56F, to = from + capitals * 0.34F * grown;
      Soft.stroke((x + dx * from) * k, (y + dy * from) * k, (x + dx * to) * k, (y + dy * to) * k, capitals * 0.15F * k,
          Math.round((color >>> 24) * grown) << 24 | color & 0xFFFFFF, devicePx());
    }
  }

  /**
   * Returns the name of a profile as it is shown.
   *
   * <p>A name the player chose is never translated.
   */
  private static String profileName(String name) {
    return name.equals("Default") ? T.in("profile", name) : T.raw(name);
  }

  /**
   * Returns the room for the name on the profile button.
   *
   * <p>It is made for "Default" and follows the name in other languages.
   */
  private float profileRoom() {
    float wanted = T.language().equals("en") ? 44 : Math.max(20, Math.min(70, (float) Math.ceil(width("§l" + profileName(menu.activeProfile), 1.1F))));
    float room = Math.min(wanted, headerRoom() - editWidth() - 9 - 49);
    return room < 20 ? 0 : room;
  }

  /**
   * Returns the room the tabs leave in the header.
   *
   * <p>In a small window with wide letters, the buttons there drop their words, starting with the name of the profile.
   */
  private float headerRoom() {
    float[] last = nav(navCount() - 1);
    return panelX + panelW - 44 - last[0] - last[2] - 8;
  }

  private float editWidth() {
    float wide = Math.max(83, (float) Math.ceil(width("§lEdit HUD", 1.1F)) + 38);
    return wide + 9 + 41 <= headerRoom() ? wide : 32;
  }

  private float[] profileButton() {
    float room = profileRoom(), wide = room == 0 ? 41 : room + 49;
    return new float[] {editButton()[0] - 9 - wide, panelY + 11, wide, 24};
  }

  private float[] editButton() {
    float wide = editWidth();
    return new float[] {panelX + panelW - 44 - wide, panelY + 11, wide, 24};
  }

  private void label(String s, float[] box, int color) {
    if ((color = ink(color)) != 0)
      Type.label(s, (box[0] + box[2] / 2) * k, (box[1] + box[3] / 2) * k, 11 * k, color);
  }

  private int activeNav() {
    if (details() || menu.view == ModuleMenu.View.CARDS) return 0;
    if (menu.view == ModuleMenu.View.COSMETICS) return 2;
    return menu.view == ModuleMenu.View.SETTINGS ? 1 : -1;
  }

  private boolean searchShown() {
    return menu.view != ModuleMenu.View.COSMETICS;
  }

  /**
   * The width of the search box over the mods.
   */
  private static final float SEARCH = 136;

  private float[] searchBox() {
    if (menu.view == ModuleMenu.View.CARDS)
      return new float[] {contentX, contentY + 10, Math.max(27, Math.min(SEARCH, filter(0)[0] - contentX - 8)), 24};
    return new float[] {panelX + panelW - 176, panelY + 11, 135, 24};
  }

  private float[] closeButton() {
    return new float[] {panelX + panelW - 34, panelY, 34, HEADER};
  }

  private void header(float mx, float my) {
    float middle = panelY + HEADER / 2;
    if (closingAt == 0 && emblem()) {
      Emblem.beneath();
      dev.sui.sapphire.Images.draw(LOGO, (panelX + 13) * k, (middle - 9) * k, 18 * k, scale, a(-1));
    }
    // a single plate glides between the tabs
    int active = activeNav();
    float on = lit("nav", active >= 0);
    if (active >= 0) {
      float[] to = nav(active);
      float x = glide("nav x", to[0]), pw = glide("nav w", to[2]);
      plate(new float[] {x, to[1], pw, to[3]}, mix(0x00252B36, 0xFF252B36, on));
    }
    for (int i = 0; i < navCount(); i++) {
      float[] a = nav(i);
      float hover = hot(key("nav", i), over(a, mx, my)), t = Math.max(lit(key("nav", i), i == active), hover);
      if (i != active) plate(a, mix(CLEAR, 0x0DFFFFFF, hover));
      label("§l" + NAV[i], a, mix(0xFFAFB9CC, -1, t));
    }
    if (navCount() > CLIPS) newTicks(CLIPS, lit("clips new", dev.sui.feature.clips.ClipsModule.isNew()));
    float[] close = closeButton();
    float closeHot = hot("close", over(close, mx, my));
    fill(close[0] + 9.5F, middle - 8.5F, 17, 17, 5, mix(CLEAR, 0x14FFFFFF, closeHot));
    glyph("x", close[0] + 12, middle - 6, 12, mix(0xFFA8AEBB, 0xFFFFFFFF, closeHot));
    if (!searchShown()) return;
    if (menu.view == ModuleMenu.View.CARDS) {
      float[] profile = profileButton(), edit = editButton();
      float t = hot("profiles", profilesOpen || over(profile, mx, my));
      plate(profile, mix(0xFF1D212A, 0xFF2C3543, t));
      glyph("user", profile[0] + 7, middle - 6.5F, 13, -1);
      glyph("chevron-down", profile[0] + profile[2] - 19, middle - 6, 12, -1);
      String name = "§l" + profileName(menu.activeProfile), shown = profileRoom() == 0 ? "" : trim(name, profileRoom());
      label(shown, profile, -1);
      if (over(profile, mx, my) && !shown.equals(name)) hint = profileName(menu.activeProfile);
      float editHot = hot("edit hud", over(edit, mx, my));
      plate(edit, mix(0xFF4386FC, 0xFF6CA2FF, editHot));
      // the icon and the words are centered as one group
      boolean words = edit[2] > 32;
      float from = edit[0] + (edit[2] - (words ? 18 + width("§lEdit HUD", 1.1F) : 13)) / 2;
      glyph("move", from, middle - 6.5F, 13, 0xFF071223);
      if (!words && over(edit, mx, my)) hint = "Edit HUD";
      if (words && ink(0xFF071223) != 0) Type.left("§lEdit HUD", (from + 18) * k, middle * k, 11 * k, ink(0xFF071223));
    }
    float[] box = searchBox();
    middle = box[1] + box[3] / 2;
    boolean focused = menu.search != null && menu.search.isFocused();
    float focus = lit("search", focused), boxHot = hot("search", over(box, mx, my));
    fill(box[0], box[1], box[2], box[3], 6, 0xFF090C10);
    outline(box[0], box[1], box[2], box[3], 6, mix(mix(0xFF2D333E, 0xFF495369, boxHot), 0xFF619EFF, focus));
    glyph("search", box[0] + 7, middle - 6.5F, 13, mix(0xFF8D98AA, 0xFFA8AEBB, focus));
    if (menu.search == null) return;
    boolean typed = !menu.search.getText().isEmpty();
    String placeholder = details() || menu.view == ModuleMenu.View.SETTINGS ? "Search settings"
        : menu.view == ModuleMenu.View.PROFILES ? "Search profiles" : category == 0 ? "Search all mods" : T.f("Search %s", T.t(MODULE_GROUPS[category]));
    input(menu.search, box[0] + 27, middle, box[2] - 33 - (typed ? 14 : 0), placeholder);
    if (typed) glyph("x", box[0] + box[2] - 16, middle - 4.5F, 9, inside(box[0] + box[2] - 20, box[1], 20, box[3], mx, my) ? -1 : 0xFF727987);
  }

  private float[] railBox() {
    float[] button = profileButton();
    float height = Math.min(9, menu.profileNames.size() + 1) * 18 + 38;
    return new float[] {button[0] + button[2] - 150, panelY + 42, 150, height};
  }

  private float railTop() {
    return railBox()[1] + 6;
  }

  private float railHeight() {
    return railEdit()[1] - 7 - railTop();
  }

  private List<String> profileList() {
    List<String> all = new ArrayList<>();
    all.add("Default");
    all.addAll(menu.profileNames);
    return all;
  }

  private float[] railRow(int index) {
    float[] b = railBox();
    return new float[] {b[0] + 5, railTop() + index * 18 - railScroll, b[2] - 10, 17};
  }

  private float[] railEdit() {
    float[] b = railBox();
    return new float[] {b[0] + 5, b[1] + b[3] - 24, b[2] - 10, 19};
  }

  private void rail(float mx, float my, int wheel) {
    float[] b = railBox();
    fill(b[0], b[1], b[2], b[3], 8, 0xFF1B2029);
    outline(b[0], b[1], b[2], b[3], 8, 0x1CFFFFFF);
    List<String> list = profileList();
    float top = railTop(), height = railHeight();
    railMax = Math.max(0, list.size() * 18 - 1 - height);
    boolean pointer = inside(b[0], top, b[2], height, mx, my);
    if (wheel != 0 && pointer) railTarget -= wheel * 36;
    railTarget = Math.max(0, Math.min(railMax, railTarget));
    if (barDrag != 3) railScroll = Math.min(railMax, approach(railScroll, railTarget, GLIDE));
    clip(b[0] + 1, top, b[2] - 2, height);
    try {
      for (int i = 0; i < list.size(); i++) {
        float[] a = railRow(i);
        if (a[1] + a[3] < top || a[1] > top + height) continue;
        String name = list.get(i);
        boolean active = name.equals(menu.activeProfile), hover = pointer && over(a, mx, my), editable = !name.equals("Default");
        String id = "profile:" + name;
        float t = hot(id, hover), on = lit(id, active);
        fill(a[0], a[1], a[2], a[3], 5, mix(mix(CLEAR, 0x10FFFFFF, t), 0x244F8DFF, on));
        fill(a[0] + 1, a[1] + 4, 2, a[3] - 8, 1, mix(0x004F8DFF, 0xFF4F8DFF, on));
        boolean sure = armed(id), tools = editable && hover;
        String label = sure ? "Delete?" : trim(profileName(name), a[2] - 16 - (tools ? 28 : 0));
        left(label, a[0] + 8, a[1] + a[3] / 2, sure ? DANGER : mix(0xFFDDE1E8, 0xFFFFFFFF, Math.max(t, on)));
        if (tools) {
          boolean pencil = inside(a[0] + a[2] - 30, a[1], 14, a[3], mx, my), bin = inside(a[0] + a[2] - 16, a[1], 16, a[3], mx, my);
          glyph("pencil", a[0] + a[2] - 28, a[1] + 3.5F, 10, pencil ? -1 : 0xFF727987);
          glyph("trash-2", a[0] + a[2] - 14, a[1] + 3.5F, 10, bin || sure ? DANGER : 0xFF727987);
        }
      }
    } finally {
      unclip();
    }
    scrollbar(3, b[0] + b[2] - 4, top, height, railScroll, railMax, list.size() * 18 - 1, mx, my);
    float[] edit = railEdit();
    rect(edit[0], edit[1] - 4, edit[2], px, 0x22FFFFFF);
    float t = hot("rail edit", over(edit, mx, my));
    fill(edit[0], edit[1], edit[2], edit[3], 5, mix(CLEAR, 0x10FFFFFF, t));
    left(trim("Manage profiles", edit[2] - 12), edit[0] + 8, edit[1] + edit[3] / 2, mix(0xFFA8AEBB, -1, t));
  }

  private boolean railClick(float mx, float my) {
    float[] b = railBox();
    if (!over(b, mx, my)) return false;
    if (over(railEdit(), mx, my)) {
      Gfx.click();
      manageFromMods = true;
      modsQuery = menu.search == null ? "" : menu.search.getText();
      profilesOpen = false;
      clearSearch();
      menu.selected = null;
      menu.view = ModuleMenu.View.PROFILES;
      return true;
    }
    if (!inside(b[0], railTop(), b[2], railHeight(), mx, my)) return true;
    List<String> list = profileList();
    for (int i = 0; i < list.size(); i++) {
      float[] a = railRow(i);
      if (!over(a, mx, my)) continue;
      String name = list.get(i);
      Gfx.click();
      if (!name.equals("Default") && inside(a[0] + a[2] - 16, a[1], 16, a[3], mx, my)) {
        if (confirm("profile:" + name)) {
          menu.deleteProfile(name);
          menu.globalSettings = null;
        }
      } else if (!name.equals("Default") && inside(a[0] + a[2] - 30, a[1], 14, a[3], mx, my)) {
        profilesOpen = false;
        menu.beginProfileEdit(name, true);
      } else {
        profilesOpen = false;
        if (!name.equals(menu.activeProfile)) useProfile(name);
      }
      return true;
    }
    return true;
  }

  /**
   * Switch to another profile.
   *
   * <p>The rows of the Settings page are copies of the old values, so they are read again.
   */
  private void useProfile(String name) {
    menu.switchProfile(name);
    menu.globalSettings = null;
    controls = null;
  }

  private float tileWidth() {
    return (fullW - TILE_GAP * (COLUMNS - 1)) / COLUMNS;
  }

  private float[] tile(int index) {
    float size = tileWidth();
    return new float[] {contentX + index % COLUMNS * (size + TILE_GAP), moduleTop + index / COLUMNS * (TILE_HEIGHT + TILE_GAP) - moduleScroll, size, TILE_HEIGHT};
  }

  private static float[] tileState(float[] t) {
    return new float[] {t[0] + t[2] - 40, t[1] + 5, 35, 28};
  }

  private float[] filter(int index) {
    float x = contentX + fullW;
    boolean tight = tightFilters();
    for (int i = MODULE_GROUPS.length; i > index; i--) x -= filterWidth(i, tight) + (tight ? 2 : 4);
    float wide = filterWidth(index, tight);
    return new float[] {x - wide, contentY + 10, wide, 24};
  }

  private float groupWidth(int index) {
    return chipWidth(index == MODULE_GROUPS.length ? SORT : MODULE_GROUPS[index]);
  }

  private float filterWidth(int index, boolean tight) {
    return groupWidth(index) - (tight ? 8 : 0);
  }

  /**
   * Whether the filters are drawn closer together.
   *
   * <p>This is needed for wide letters in a small window, where the search box also gives up what is still missing.
   */
  private boolean tightFilters() {
    float all = 0;
    for (int i = 0; i <= MODULE_GROUPS.length; i++) all += groupWidth(i) + 4;
    return all > fullW - SEARCH - 6;
  }

  private float[] sortButton() {
    return filter(MODULE_GROUPS.length);
  }

  static String glyphName(ModuleMenu.Card card) {
    return card.bridgeMod != null && !Glyphs.known(card.name) ? card.bridgeMod.id : card.name;
  }

  private boolean matches(ModuleMenu.Card card, String query) {
    return inGroup(card, query) && (query.isEmpty() || T.finds(card.name, query) || T.finds(shown(card.name), query));
  }

  private boolean inGroup(ModuleMenu.Card card, String query) {
    if (hiddenExtra(card)) return false;
    boolean niche = NICHE_MODULES.contains(card.name);
    if (category == 0) return !niche || !query.isEmpty();
    if (category == NICHE || niche) return category == NICHE && niche;
    int group = Glyphs.of(glyphName(card)).group;
    boolean hud = card.nativeModule != null && card.nativeModule.hasHud();
    return category == group || category == Glyphs.HUD && hud;
  }

  /**
   * Returns the tiles on the Mods page in the order of the menu or by name, with the group and search applied.
   */
  List<ModuleMenu.Card> cards() {
    String query = query();
    List<ModuleMenu.Card> out = new ArrayList<>();
    for (ModuleMenu.Card card : menu.allCards) if (matches(card, query)) out.add(card);
    if (out.isEmpty() && !query.isEmpty())
      for (ModuleMenu.Card card : menu.allCards)
        if (inGroup(card, query) && (T.finds(card.search, query) || card.translated().contains(T.fold(query)) || T.finds(Glyphs.of(glyphName(card)).about, query))) out.add(card);
    if (alphabetical) {
      java.util.Comparator<String> order = T.order();
      java.util.Collections.sort(out, (first, second) -> order.compare(shown(first.name), shown(second.name)));
    }
    return out;
  }

  private void modsPage(float mx, float my, int wheel) {
    for (int i = 0; i <= MODULE_GROUPS.length; i++) {
      boolean sort = i == MODULE_GROUPS.length;
      String title = sort ? SORT : MODULE_GROUPS[i];
      float[] box = filter(i);
      boolean hover = over(box, mx, my);
      float t = hot(title, hover), on = lit(title, sort ? alphabetical : category == i);
      plate(box, mix(mix(CLEAR, 0xFF20242C, t), 0xFF1C3458, on));
      label(title, box, mix(mix(0xFFAFB9CC, -1, t), 0xFFA9CEFF, on));
    }
    String query = query();
    if (!query.equals(lastQuery)) {
      moduleScroll = moduleTarget = 0;
      lastQuery = query;
    }
    moduleTop = contentY + 43;
    moduleHeight = Math.max(0, panelY + panelH - MARGIN - moduleTop);
    List<ModuleMenu.Card> list = cards();
    int count = list.size();
    float pitch = TILE_HEIGHT + TILE_GAP;
    contentHeight = count == 0 ? 0 : (count + COLUMNS - 1) / COLUMNS * pitch - TILE_GAP;
    moduleMax = Math.max(0, (float) Math.ceil(contentHeight - moduleHeight));
    boolean pointer = inside(contentX, moduleTop, fullW, moduleHeight, mx, my);
    if (wheel != 0 && pointer) moduleTarget -= wheel * pitch;
    moduleTarget = Math.max(0, Math.min(moduleMax, moduleTarget));
    if (barDrag != 1) moduleScroll = approach(moduleScroll, moduleTarget, GLIDE);
    moduleScroll = Math.max(0, Math.min(moduleMax, moduleScroll));
    int first = (int) (moduleScroll / pitch) * COLUMNS;
    float entered = (now - gridAt) / 1.0e9F;
    float fringe = fringe();
    clip(contentX - fringe, moduleTop - fringe, fullW + 2 * fringe, moduleHeight + 2 * fringe);
    try {
      float keep = fade;
      for (int i = 0; i < count; i++) {
        float[] a = tile(i);
        if (a[1] + a[3] <= moduleTop || a[1] >= moduleTop + moduleHeight) continue;
        // tiles appear one after another, each fading in and rising into place
        float arrive = settle((entered - Math.min(14, Math.max(0, i - first)) * STAGGER) / TILE_IN);
        fade = keep * arrive;
        card(list.get(i), a[0], a[1] + snap((1 - arrive) * 6), a[2], pointer ? mx : -200, pointer ? my : -200);
      }
      fade = keep;
      if (count == 0) text(query.isEmpty() ? "Nothing in this group" : T.f("No mods match \"%s\"", trim(query, 160)), contentX + 2, moduleTop + 12, 0xFF727987);
    } finally {
      unclip();
    }
    // fade as a row crosses an edge, and ease back out before it settles
    float partial = moduleScroll % pitch;
    float cut = Math.min(partial, pitch - partial);
    if (cut > 0)
      edges(contentX - fringe, moduleTop - fringe, fullW + 2 * fringe, moduleHeight + 2 * fringe, cut, 2 * cut);
    scrollbar(1, panelX + panelW - 8, moduleTop, moduleHeight, moduleScroll, moduleMax, contentHeight, mx, my);
  }

  private void card(ModuleMenu.Card card, float x, float y, float size, float mx, float my) {
    boolean toggles = card.toggleable(), enabled = toggles && card.enabled();
    boolean hover = inside(x, y, size, TILE_HEIGHT, mx, my);
    boolean overState = toggles && over(tileState(new float[] {x, y, size, TILE_HEIGHT}), mx, my);
    float t = hot(card, hover), on = lit(card, enabled);
    fill(x, y, size, TILE_HEIGHT, 6, mix(0xFF191D24, 0xFF202630, t));
    outline(x, y, size, TILE_HEIGHT, 6, mix(0xFF262C37, 0xFF495369, t));
    moduleGlyph(glyphName(card), x + 10, y + 11, 16, mix(0xFF9AA5B8, 0xFF78AFFF, on));
    float gear = x + size - (toggles ? 53 : 21), room = gear - x - 51;
    String name = T.t("§l" + shown(card.name));
    String shownName = trim(name, room / 1.1F);
    text(shownName, x + 35, y + 8, 1.1F, 0xFFEEF2FA);
    boolean blocked = card.serverBlocked();
    String about = T.t(blocked ? "Disabled by the server" : Glyphs.of(glyphName(card)).about);
    String shown = trim(about, room);
    text(shown, x + 35, y + 22, blocked ? DANGER : 0xFFAAB3C2);
    if (hover && !shownName.equals(name)) hint = shown(card.name);
    else if (hover && !shown.equals(about)) hint = about;
    // the whole tile opens the options, so the gear only brightens slightly with it and gets its own plate when hovered
    boolean overGear = hover && !overState && inside(gear - 11, y + 4, 22, TILE_HEIGHT - 8, mx, my);
    float open = hot(key(card, "options"), overGear);
    fill(gear - 8.5F, y + 10.5F, 17, 17, 5, mix(CLEAR, 0x0FFFFFFF, open));
    glyph("settings", gear - 6.5F, y + 12.5F, 13, mix(mix(0xFF7C8799, 0xFF909BAE, t), 0xFFC3CCDB, open));
    if (!toggles) return;
    toggle(x + size - 39, y + 12, 29, 14, key(card, "roll"), enabled, overState);
  }

  interface Flag {
    boolean get();
  }

  abstract class Row {
    final String label;

    /**
     * An explanation of the option. Only used by the search.
     */
    final String tip;

    /**
     * What the eased values of the row are remembered by, which is the setting itself or its heading and label.
     */
    Object id;

    /**
     * Whether the row differs from its default. Only set if it can be reset.
     */
    Flag changed;
    Runnable reset;

    /**
     * Whether the row was just shown by opening Advanced, which makes it fade in.
     */
    boolean fresh;

    /**
     * Whether the label is bold and in the accent color, which marks the profile or preset in use.
     */
    boolean strong;

    /**
     * Whether the row currently applies.
     *
     * <p>Rows slide open and shut.
     */
    boolean shown = true;
    float presence = 1;

    /**
     * The option that keeps this one from having an effect.
     *
     * <p>While set, the row is dimmed and says why.
     */
    String waits;

    /**
     * How far the row is indented, which is the case for the rows of an open fold.
     */
    float inset;

    /**
     * The words the search finds the row by.
     */
    String found;
    float resetX = Float.NaN;

    Row(String label, String tip) {
      this.label = label;
      this.tip = tip == null ? "" : tip;
    }

    float pitch() {
      return ROW;
    }

    float height() {
      return HEIGHT;
    }

    /**
     * Draw the control at the right.
     *
     * @return The room it takes from the label.
     */
    abstract float control(float x, float y, float rw, boolean hover, float mx, float my);

    void click(float mx, float x, float y, float rw) {}

    void drag(float mx) {}

    Row resets(Flag changed, Runnable reset) {
      this.changed = changed;
      this.reset = reset;
      return this;
    }

    void draw(float x, float y, float rw, float mx, float my) {
      boolean hover = dragRow == null ? inside(x, y, rw, HEIGHT, mx, my) : id != null && id.equals(dragRow.id);
      float t = hot(id, hover);
      if (t > 0.01F) fill(x - 5, y - 1, rw + 10, HEIGHT + 2, 4, mix(CLEAR, 0x0EFFFFFF, t));
      float reserve = control(x, y, rw, hover, mx, my);
      boolean off = changed != null && changed.get();
      String shown = trim(strong ? "§l" + label : label, Math.max(0, rw - reserve - 6 - (off ? 14 : 0)));
      text(shown, x, y + 4, strong ? 0xFF8DB8FF : mix(0xE6FFFFFF, 0xFFFFFFFF, t));
      resetX = Float.NaN;
      if (off) {
        resetX = x + width(shown) + 5;
        boolean on = hover && inside(resetX - 2, y, 13, HEIGHT, mx, my);
        glyph("rotate-ccw", resetX, y + 3, 9, on ? 0xFFF2F4F8 : 0xFF727987);
      }
    }
  }

  final class Heading extends Row {
    Heading(String label) {
      super(label, "");
    }

    /**
     * Whether this is the first line of a list, which needs no space above it.
     */
    boolean first;

    @Override float pitch() {
      return first ? 19 : 28;
    }

    @Override float control(float x, float y, float rw, boolean hover, float mx, float my) {
      return 0;
    }

    @Override void draw(float x, float y, float rw, float mx, float my) {
      text("§l" + label, x, y + (first ? 3 : 12), HEADING);
    }
  }

  final class Note extends Row {
    Note(String label) {
      super(label, "");
    }

    @Override float control(float x, float y, float rw, boolean hover, float mx, float my) {
      return 0;
    }

    @Override void draw(float x, float y, float rw, float mx, float my) {
      text(trim(label, rw), x, y + 4, 0xFF727987);
    }
  }

  final class Fold extends Row {
    final boolean open;
    final Runnable flip;

    Fold(String label, boolean open, Runnable flip) {
      super(label, "");
      this.open = open;
      this.flip = flip;
    }

    @Override float control(float x, float y, float rw, boolean hover, float mx, float my) {
      return 0;
    }

    @Override void draw(float x, float y, float rw, float mx, float my) {
      boolean hover = inside(x, y, rw, HEIGHT, mx, my);
      float t = hot(id, hover);
      if (t > 0.01F) fill(x - 5, y - 1, rw + 10, HEIGHT + 2, 4, mix(CLEAR, 0x0EFFFFFF, t));
      glyph(open ? "chevron-down" : "chevron-right", x + rw - 13, y + 1.5F, 12, mix(0xFFA8AEBB, 0xFFFFFFFF, t));
      text("§l" + label, x, y + 4, mix(0xFF8DB8FF, 0xFFFFFFFF, t));
    }

    @Override void click(float mx, float x, float y, float rw) {
      Gfx.click();
      foldAt = UiClock.nanos();
      // it was opened low on the page, so its rows would be out of sight below
      if (!open) rowTarget += Math.max(0, y - rowTop - rowHeight * 0.45F);
      flip.run();
    }
  }

  final class Switch extends Row {
    final Flag value;
    final Runnable flip;

    Switch(String label, String tip, Flag value, Runnable flip) {
      super(label, tip);
      this.value = value;
      this.flip = flip;
    }

    @Override float control(float x, float y, float rw, boolean hover, float mx, float my) {
      toggle(x + rw - 25, y + 1.5F, 25, 12, id, value.get(), hover);
      return 29;
    }

    @Override void click(float mx, float x, float y, float rw) {
      Gfx.click();
      flip.run();
    }
  }

  interface Number {
    double get();
  }

  interface SetNumber {
    void set(double value, boolean done);
  }

  interface Act {
    void run(float rightX, float rowY);
  }

  final class Slider extends Row {
    final Number value;
    final double min, max;
    final SetNumber set;

    /**
     * Opens a box to type the exact value, if it can be typed.
     */
    Act type;

    /**
     * The colors the track runs through instead of a filled part.
     */
    int[] colors;

    Slider(String label, String tip, Number value, double min, double max, SetNumber set) {
      super(label, tip);
      this.value = value;
      this.min = min;
      this.max = max;
      this.set = set;
    }

    private float[] track(float x, float rw) {
      float right = x + rw - 46, left = Math.max(x + rw * 0.42F + 12, right - 118);
      return new float[] {left, Math.max(10, right - left)};
    }

    @Override float control(float x, float y, float rw, boolean hover, float mx, float my) {
      float[] t = track(x, rw);
      float target = max == min ? 0 : (float) Math.max(0, Math.min(1, (value.get() - min) / (max - min)));
      boolean held = dragRow != null && id != null && id.equals(dragRow.id);
      // the knob follows the mouse exactly while it is held, and glides if the value changes in any other way
      Object knob = key(id, "knob");
      if (held) switches.put(knob, new float[] {target});
      float fraction = held ? target : ease(switches, knob, target, SWITCH);
      if (colors != null) spectrum(t[0], y + 5.5F, t[1], 4, colors);
      else fill(t[0], y + 6, t[1], 3, 1.5F, 0x24FFFFFF);
      if (colors == null && fraction > 0.001F) fill(t[0], y + 6, Math.max(3, t[1] * fraction), 3, 1.5F, 0xFF4F8DFF);
      float grip = hot(knob, held || hover && mx >= t[0] - 5 && mx <= t[0] + t[1] + 5);
      if (colors != null) fill(t[0] + t[1] * fraction - 3.5F - grip * 0.5F, y + 2 - grip * 0.5F, 7 + grip, 11 + grip, 3, 0xFF111419);
      fill(t[0] + t[1] * fraction - 2.5F - grip * 0.5F, y + 3 - grip * 0.5F, 5 + grip, 9 + grip, 2, -1);
      String s = T.number(ModuleMenu.format(value.get()));
      boolean typing = type != null && hover && (ctrlDown() || mx > t[0] + t[1] + 5);
      text(s, x + rw - width(s), y + 4, typing ? 0xFFFFFFFF : hover ? 0xE6FFFFFF : 0xB0FFFFFF);
      return x + rw - t[0] + 6;
    }

    @Override void click(float mx, float x, float y, float rw) {
      float[] t = track(x, rw);
      if (ctrlDown() || mx > t[0] + t[1] + 5) {
        if (type == null) return;
        Gfx.click();
        type.run(x + rw, y);
      } else if (mx >= t[0] - 5) {
        // only the track changes the value, not a click on the label
        dragRow = this;
        dragX = t[0];
        dragW = t[1];
        drag(mx);
      }
    }

    @Override void drag(float mx) {
      double amount = Math.max(0, Math.min(1, (mx - dragX) / Math.max(1, dragW)));
      set.set(min + (max - min) * amount, false);
    }

    void release() {
      set.set(value.get(), true);
    }
  }

  private static boolean ctrlDown() {
    return Keyboard.isKeyDown(Keyboard.KEY_LCONTROL) || Keyboard.isKeyDown(Keyboard.KEY_RCONTROL);
  }

  interface Text {
    String get();
  }

  /**
   * A value on a small button at the right, such as a choice, key, text or color, that does something when clicked.
   */
  final class Value extends Row {
    final Text value;
    final Act act;
    final Flag active;
    final Integer swatch;

    /**
     * Steps a choice back, which is the left half of its button.
     */
    Act back;

    /**
     * Returns the name of something else that uses the same key, or null.
     */
    Text clash;
    float size;

    Value(String label, String tip, Text value, Flag active, Act act) {
      this(label, tip, value, active, null, act);
    }

    Value(String label, String tip, Text value, Flag active, Integer swatch, Act act) {
      super(label, tip);
      this.value = value;
      this.act = act;
      this.active = active;
      this.swatch = swatch;
    }

    @Override float control(float x, float y, float rw, boolean hover, float mx, float my) {
      float right = x + rw;
      if (swatch != null) {
        size = 18;
        float t = hot(key(id, "swatch"), hover && mx >= right - 22);
        fill(right - 18, y + 2.5F, 18, 10, 3, 0xFF000000 | swatch & 0xFFFFFF);
        outline(right - 18, y + 2.5F, 18, 10, 3, mix(0x2EFFFFFF, 0xB0FFFFFF, t));
        return 22;
      }
      String s = value.get();
      if (s == null || s.isEmpty() || s.equalsIgnoreCase("None") && clash != null) s = "Not set";
      float arrows = back == null ? 0 : 18;
      size = Math.max(48, Math.min(rw * 0.58F - 4, width(s) + 12 + arrows));
      boolean inRows = top <= my && my < bottom;
      boolean waiting = active != null && active.get();
      String other = clash == null || waiting ? null : clash.get();
      if (other != null && hover) hint = T.f("Also used by %s", T.t(other));
      smallButton(trim(s, size - 8 - arrows), right - size, y, size, HEIGHT, waiting, key(id, "value"), mx, inRows ? my : -200, other != null);
      if (back != null) {
        boolean on = hover && mx >= right - size, goBack = on && mx < right - size / 2;
        glyph("chevron-left", right - size + 2, y + 3, 9, on && goBack ? -1 : 0xFF727987);
        glyph("chevron-right", right - 11, y + 3, 9, on && !goBack ? -1 : 0xFF727987);
      }
      return size + 4;
    }

    @Override void click(float mx, float x, float y, float rw) {
      // only the button does it, not the whole row
      if (mx < x + rw - size - 4) return;
      Gfx.click();
      if (back != null && mx < x + rw - size / 2) back.run(x + rw, y);
      else act.run(x + rw, y);
    }
  }

  /**
   * Small buttons at the right of a row, each with its own action. Used for presets and profiles.
   */
  class Buttons extends Row {
    final String[] labels;
    final Runnable[] actions;
    final boolean active;

    Buttons(String label, String tip, boolean active, String[] labels, Runnable[] actions) {
      super(label, tip);
      this.labels = labels;
      this.actions = actions;
      this.active = active;
      strong = active;
    }

    private float[] spans(float x, float rw) {
      float[] out = new float[labels.length * 2];
      float right = x + rw;
      for (int i = labels.length - 1; i >= 0; i--) {
        float bw = Math.max(40, width(labels[i]) + 12);
        right -= bw;
        out[i * 2] = right;
        out[i * 2 + 1] = bw;
        right -= 4;
      }
      return out;
    }

    @Override float control(float x, float y, float rw, boolean hover, float mx, float my) {
      float[] s = spans(x, rw);
      for (int i = 0; i < labels.length; i++) smallButton(labels[i], s[i * 2], y, s[i * 2 + 1], HEIGHT, false, key(id, i), mx, my);
      return x + rw - s[0] + 4;
    }

    @Override void click(float mx, float x, float y, float rw) {
      float[] s = spans(x, rw);
      for (int i = 0; i < labels.length; i++)
        if (mx >= s[i * 2] && mx <= s[i * 2] + s[i * 2 + 1]) {
          Gfx.click();
          actions[i].run();
          return;
        }
    }
  }

  private float top, bottom;

  private static final class Placed {
    final Row row;
    final float y;

    Placed(Row row, float y) {
      this.row = row;
      this.y = y;
    }
  }

  /**
   * Draw rows in a scrolling list.
   *
   * <p>Only rows matching the search are drawn, along with their headings.
   */
  private void rows(List<Row> all, float x, float y0, float rw, float clipTop, float clipBottom, float mx, float my, int wheel) {
    String query = query();
    List<Row> list = new ArrayList<>();
    Row heading = null, title = null;
    String under = "";
    for (Row row : all) {
      if (row instanceof Heading) {
        heading = title = row;
        title.presence = 0;
        under = row.label;
        continue;
      }
      if (row.id == null) row.id = key(under, row.label);
      if (!query.isEmpty() && !finds(row, under, query)) continue;
      row.presence = glide(key(row.id, "shown"), row.shown ? 1 : 0);
      if (row.presence == 0) continue;
      if (title != null) title.presence = Math.max(title.presence, row.presence);
      if (heading != null) {
        ((Heading) heading).first = list.isEmpty();
        list.add(heading);
        heading = null;
      }
      list.add(row);
    }
    float total = y0 - clipTop;
    for (Row row : list) total += row.pitch() * row.presence;
    rowTop = clipTop;
    rowHeight = clipBottom - clipTop;
    rowsX = x;
    rowsW = rw;
    rowMax = Math.max(0, (float) Math.ceil(total - 4 - rowHeight));
    boolean pointer = inside(x - 5, clipTop, rw + 10, rowHeight, mx, my);
    if (wheel != 0 && pointer) rowTarget -= wheel * 2 * ROW;
    rowTarget = Math.max(0, Math.min(rowMax, rowTarget));
    if (barDrag != 2) rowScroll = approach(rowScroll, rowTarget, GLIDE);
    rowScroll = Math.max(0, Math.min(rowMax, rowScroll));
    top = clipTop;
    bottom = clipBottom;
    float unfold = settle(since(foldAt, now, UNFOLD)), keep = fade;
    clip(x - 6, clipTop, rw + 12, rowHeight);
    try {
      float y = y0 - rowScroll;
      for (int i = 0; i < list.size(); i++) {
        Row row = list.get(i);
        if (y + row.height() >= clipTop && y <= clipBottom) {
          fade = row.fresh ? keep * unfold : keep;
          // a row that slides in or out is only visible while the next one leaves it room
          fade *= Math.max(0, row.presence * 2 - 1);
          float rowX = x + row.inset, rowW = rw - row.inset;
          if (row.inset > 0) rect(x + 1, y - 2, 1, row.pitch() * row.presence, 0x38619EFF);
          // a thin line connects each label to its control
          if (row.pitch() == ROW && i + 1 < list.size() && !(list.get(i + 1) instanceof Heading))
            rect(rowX, snap(y + 17), rowW, px, 0x14FFFFFF);
          boolean waiting = row.waits != null;
          if (!(row instanceof Heading)) fade *= 1 - 0.6F * lit(key(row.id, "waits"), waiting);
          if (waiting && pointer && inside(rowX, y, rowW, row.height(), mx, my)) hint = row.waits;
          row.draw(rowX, y, rowW, mx, pointer && row.shown && !waiting ? my : -1000);
          if (row.shown && !waiting) placed.add(new Placed(row, y));
        }
        y += row.pitch() * row.presence;
      }
      fade = keep;
      if (list.isEmpty()) text(all.isEmpty() ? "Nothing to set here" : T.f("No settings match \"%s\"", trim(query, 160)), x, y0 + 2, 0xFF727987);
    } finally {
      fade = keep;
      unclip();
    }
    edges(x - 6, clipTop, rw + 12, rowHeight, rowScroll, rowMax);
    scrollbar(2, x + rw + 5, clipTop, rowHeight, rowScroll, rowMax, total - 4, mx, my);
  }

  /**
   * Whether every word of a search is in the name of the row, the heading above it or its explanation.
   */
  private static boolean finds(Row row, String under, String query) {
    String text = T.fold(row.label + ' ' + under + ' ' + row.tip + ' ' + (row.found == null ? "" : row.found) + ' ' + T.t(row.label) + ' ' + T.t(under) + ' ' + T.t(row.tip));
    for (String word : T.fold(query).split(" +")) if (!text.contains(word)) return false;
    return true;
  }

  /**
   * Add rows for typed settings with the headings of their groups.
   */
  private void settingRows(List<Row> out, List<Setting<?>> list, boolean resettable) {
    // draw one heading per group in the order the groups first appear, as the lists mix them
    java.util.Map<String, List<Setting<?>>> groups = new java.util.LinkedHashMap<>();
    for (Setting<?> s : list) groups.computeIfAbsent(s.group(), name -> new ArrayList<>()).add(s);
    for (java.util.Map.Entry<String, List<Setting<?>>> group : groups.entrySet()) {
      if (!group.getKey().isEmpty()) out.add(new Heading(shown(group.getKey())));
      // the other rows of the Style tab stand for many modules, which have defaults of their own
      for (Setting<?> s : group.getValue()) out.add(settingRow(s, label(s), resettable || s == menu.menuBackgroundChoice));
    }
  }

  /**
   * Returns the name of a setting on its row.
   *
   * <p>The name of its group is left out, as the fold or heading above says it.
   */
  private static String label(Setting<?> s) {
    String name = s.label(), known = SHOWN.get(name), prefix = s.group() + " - ";
    // the potion effect is a different word than the strength of a blur
    if (name.equals("Strength") && !s.group().equals("Hidden effects")) return T.in("blur", name);
    if (name.equals("Below")) return T.in("row", name);
    if (known != null || s.group().isEmpty() || !name.startsWith(prefix)) return shown(name);
    String rest = shown(name.substring(prefix.length()));
    return Character.toUpperCase(rest.charAt(0)) + rest.substring(1);
  }

  /**
   * Returns the position of the value box, which is on the row at the right.
   */
  private int boxX(float right) {
    return Math.round((right - 112) * k);
  }

  /**
   * The names of settings on screen where the saved name says too little.
   *
   * <p>The saved names must not change.
   */
  private static final java.util.Map<String, String> SHOWN = new java.util.HashMap<>();
  static {
    String[][] names = {
        {"Hold to show", "Show/hide while held"}, {"Armour status", "Armor status"}, {"Restyle the plain crosshair", "Customize the game's crosshair"},
        {"Sapphire Online", "Sapphire"},
        {"Default - on", "Draw this crosshair"}, {"Ally - on", "Own crosshair for allies"}, {"Foe - on", "Own crosshair for foes"},
        {"Vanilla mode", "Hotbar style"}, {"Anchor to hotbar", "Attach to the hotbar"}, {"HurtCam type", "Shake direction"}, {"reach", "Length"},
        {"Plain crosshair", "Game's crosshair"}, {"Plain - snap to centre", "Snap to center"},
        {"Plain - invert background", "Invert colors behind it"}, {"Plain - invert tint", "Tint when inverted"},
        {"Plain - colour", "Color when not inverted"}, {"Plain - own size", "Ignore GUI scale"}, {"Plain - size", "Size"},
        {"Plain - third person", "Show in third person"}, {"Plain - always in spectator", "Always show in spectator"},
        {"Fullbright", "Lighting"}, {"Full bright", "Fullbright"}, {"Raw Input", "Raw mouse input"}, {"Scroll Tweaks", "Hotbar scrolling"},
        {"Numerical Enchantments", "Show enchantment and potion levels as numbers"}};
    for (String[] name : names) SHOWN.put(name[0], name[1]);
  }

  /**
   * Returns the name of a mod or setting on screen, in English.
   */
  public static String shown(String name) {
    String words = SHOWN.get(name);
    return words != null ? words : name.replace("olour", "olor").replace("rmour", "rmor").replace("entre", "enter").replace("ehaviour", "ehavior");
  }

  /**
   * Returns a choice as it is written on the page, which is the saved value if it reads as words.
   */
  private static String choice(String value) {
    return value.equals("YAW_BASED") ? "Where the hit came from" : value.equals("OLD") ? "Always the same" : value;
  }

  /**
   * Add the rows of the Settings page.
   *
   * <p>A group with a single option needs no heading, and its "Enabled" takes the name of the group. These come first, so
   * none of them looks like a part of the group above it.
   */
  private void globalRows(List<Row> out) {
    java.util.Map<String, List<Setting<?>>> groups = new java.util.LinkedHashMap<>();
    for (Setting<?> s : menu.globalSettings) groups.computeIfAbsent(s.group(), name -> new ArrayList<>()).add(s);
    List<Setting<?>> rest = new ArrayList<>();
    for (java.util.Map.Entry<String, List<Setting<?>>> group : groups.entrySet()) {
      List<Setting<?>> list = group.getValue();
      final Setting<?> on = list.get(0);
      if (list.size() == 1) out.add(settingRow(on, on.name().equals("Enabled") ? shown(group.getKey()) : shown(on.name()), true));
      else if (group.getKey().equals("Numerical Enchantments") && list.size() == 2 && on instanceof Setting.Toggle && list.get(1) instanceof Setting.Toggle) {
        // the module and its only option do nothing without each other, so they share a switch
        final Setting.Toggle module = (Setting.Toggle) on, digits = (Setting.Toggle) list.get(1);
        Row row = new Switch(shown(group.getKey()), digits.tooltip(), () -> module.get() && digits.get(), () -> {
          boolean to = !(module.get() && digits.get());
          if (to && !digits.get()) {
            digits.set(true);
            menu.afterChange(digits);
          }
          if (module.get() != to) {
            module.set(to);
            menu.afterChange(module);
          }
          menu.saveCurrent();
        });
        row.id = module;
        row.resets(() -> (module.get() && digits.get()) != (module.defaultValue() && digits.defaultValue()), () -> {
          reset(Arrays.asList(module, digits));
          menu.saveCurrent();
        });
        out.add(row);
      } else rest.addAll(list);
    }
    settingRows(out, rest, true);
  }

  private Row settingRow(final Setting<?> s, String label, boolean resettable) {
    Row row = settingControl(s, label);
    row.id = s;
    row.found = s.name();
    row.shown = s.shown();
    if (resettable && !(row instanceof Note) && !(s instanceof Setting.Action))
      row.resets(() -> ModuleMenu.changed(s), () -> {
        s.reset();
        menu.afterChange(s);
        menu.saveCurrent();
      });
    return row;
  }

  private Row settingControl(final Setting<?> s, String label) {
    if (s instanceof Setting.Toggle) {
      final Setting.Toggle t = (Setting.Toggle) s;
      return new Switch(label, s.tooltip(), t::get, () -> {
        t.set(!t.get());
        menu.afterChange(t);
        menu.saveCurrent();
      });
    }
    if (s instanceof Setting.Slider) {
      final Setting.Slider sl = (Setting.Slider) s;
      Slider slider = new Slider(label, s.tooltip(), sl::get, sl.min(), sl.max(), (v, done) -> {
        sl.set((float) v);
        menu.afterChange(sl);
        if (done) menu.saveCurrent();
      });
      slider.colors = ColorGradingModule.track(sl);
      slider.type = (right, rowY) -> menu.beginNativeEdit(sl, boxX(right), rowY * k);
      return slider;
    }
    if (s instanceof Setting.Color) {
      final Setting.Color c = (Setting.Color) s;
      return new Value(label, s.tooltip(), () -> "", null, c.get(), (right, rowY) -> openPalette(c, right, rowY));
    }
    if (s instanceof Setting.Choice) {
      final Setting.Choice c = (Setting.Choice) s;
      Value value = new Value(label, s.tooltip(), () -> T.in(label, choice(c.get())), null, (right, rowY) -> {
        c.next();
        menu.afterChange(c);
        menu.saveCurrent();
      });
      if (c.choices().size() > 2)
        value.back = (right, rowY) -> {
          int at = c.choices().indexOf(c.get()), count = c.choices().size();
          c.set(c.choices().get(((at < 0 ? 0 : at) + count - 1) % count));
          menu.afterChange(c);
          menu.saveCurrent();
        };
      return value;
    }
    if (s instanceof Setting.Key) {
      final Setting.Key key = (Setting.Key) s;
      Value value = new Value(label, s.tooltip(), () -> menu.editing == key ? "Press a key" : ModuleMenu.keyName(key.code()),
          () -> menu.editing == key, (right, rowY) -> {
            menu.editing = key;
            menu.editField = null;
          });
      value.clash = () -> KeyClash.with(key.code(), key);
      return value;
    }
    if (s instanceof Setting.Folder) {
      final Setting.Folder folder = (Setting.Folder) s;
      return new Value(label, s.tooltip(), folder::shownPath, null, (right, rowY) -> folder.choose());
    }
    if (s instanceof Setting.Text) {
      final Setting.Text t = (Setting.Text) s;
      return new Value(label, s.tooltip(), t::get, null, (right, rowY) -> menu.beginNativeTextEdit(t, boxX(right), rowY * k));
    }
    if (s instanceof Setting.Action) {
      final Setting.Action action = (Setting.Action) s;
      return new Buttons(label, s.tooltip(), false, new String[] {action.button()}, new Runnable[] {action::run});
    }
    return new Note(label);
  }

  /**
   * Add rows for the options of another mod, with one heading per section.
   */
  private void bridgeRows(List<Row> out, dev.sui.gui.ConfigSnapshot.Mod mod) {
    for (ConfigSnapshot.Section section : mod.sections) {
      List<ConfigSnapshot.Row> rows = ModuleMenu.supportedRows(section);
      if (rows.isEmpty()) continue;
      if (mod.sections.size() > 1 || !section.name.equalsIgnoreCase(mod.name)) out.add(new Heading(section.name));
      for (final ConfigSnapshot.Row row : rows) {
        Row made = bridgeRow(row);
        made.id = row;
        if (row.kind != ConfigSnapshot.Kind.INFO && row.kind != ConfigSnapshot.Kind.BUTTON && !(made instanceof Note))
          made.resets(() -> ModuleMenu.changed(row), row::reset);
        out.add(made);
      }
    }
  }

  /**
   * Step a choice of another mod forward or back.
   */
  private static void step(ConfigSnapshot.Row row, int by) {
    if (row.options.isEmpty()) return;
    Object old = row.get();
    int count = row.options.size();
    int at = old instanceof java.lang.Number ? ((java.lang.Number) old).intValue() : row.options.indexOf(ModuleMenu.valueText(old));
    at = ((Math.max(0, at) + by) % count + count) % count;
    row.set(old instanceof java.lang.Number ? ModuleMenu.typed(at, old) : row.options.get(at));
  }

  private Row bridgeRow(final ConfigSnapshot.Row row) {
    switch (row.kind) {
      case TOGGLE:
        return new Switch(row.label, row.tooltip, () -> Boolean.TRUE.equals(row.get()), () -> row.set(!Boolean.TRUE.equals(row.get())));
      case SLIDER:
      case NUMBER: {
        Slider slider = new Slider(row.label, row.tooltip, () -> ModuleMenu.number(row.get()), row.min, row.max, (v, done) -> {
          Object old = row.get();
          if (done) row.set(ModuleMenu.typed(v, old));
          else row.setLive(ModuleMenu.typed(v, old));
        });
        slider.type = (r, y) -> menu.beginEdit(row, ModuleMenu.valueText(row.get()), boxX(r), y * k);
        return slider;
      }
      case DROPDOWN: {
        Value value = new Value(row.label, row.tooltip, () -> ModuleMenu.valueText(row.get()), null, (r, y) -> step(row, 1));
        if (row.options.size() > 2) value.back = (r, y) -> step(row, -1);
        return value;
      }
      case KEYBIND: {
        Value value = new Value(row.label, row.tooltip, () -> menu.editing == row && menu.editField == null ? "Press a key" : ModuleMenu.keyName(row.get()),
            () -> menu.editing == row && menu.editField == null, (r, y) -> {
              menu.editing = row;
              menu.editOriginal = row.get();
            });
        value.clash = () -> {
          Object code = row.get();
          return code instanceof java.lang.Number ? KeyClash.with(((java.lang.Number) code).intValue(), row.id) : null;
        };
        return value;
      }
      case COLOR:
        return new Value(row.label, row.tooltip, () -> "", null, ModuleMenu.color(row.get()), (r, y) ->
            menu.beginColorEdit(row, row.get(), boxX(r), y * k));
      case TEXT:
        return new Value(row.label, row.tooltip, () -> ModuleMenu.valueText(row.get()), null, (r, y) ->
            menu.beginEdit(row, ModuleMenu.valueText(row.get()), boxX(r), y * k));
      case BUTTON:
        return new Value(row.label, row.tooltip, () -> "Run", null, (r, y) -> row.set(null));
      default:
        return new Note(T.f("%s: %s", T.t(row.label), T.t(ModuleMenu.valueText(row.get()))));
    }
  }

  private static boolean hiddenExtra(ModuleMenu.Card card) {
    return card != null && card.nativeModule instanceof InputExtra
        && !((InputExtra) card.nativeModule).visible();
  }

  private static float pickerWidth(float rw) {
    return Math.min(228, rw * 0.68F);
  }

  private static String choiceNames(Choices choices, int first) {
    String names = choices.name;
    for (int i = first; i < first + choices.perLine && i < choices.count(); i++) names += " " + choices.label(i);
    return names;
  }

  /**
   * One line of the buttons of {@link Choices}.
   */
  final class ChoiceLine extends Row {
    final Choices choices;
    final int first;

    /**
     * @param named Whether the line has the name of the choices beside it.
     */
    ChoiceLine(Choices choices, int first, boolean named, boolean searching) {
      super(named ? choices.name : "", searching && !named ? choiceNames(choices, first) : "");
      this.choices = choices;
      this.first = first;
      id = key(choices, first);
    }

    private float stride(float rw) {
      return (pickerWidth(rw) + 3) / choices.perLine;
    }

    @Override float control(float x, float y, float rw, boolean hover, float mx, float my) {
      float width = pickerWidth(rw), stride = stride(rw), left = x + rw - width;
      for (int i = first; i < first + choices.perLine && i < choices.count(); i++)
        smallButton(trim(choices.label(i), stride - 9), left + (i - first) * stride, y, stride - 3, HEIGHT, choices.on(i), key(choices, -1 - i), mx, my);
      return width;
    }

    @Override void click(float mx, float x, float y, float rw) {
      float offset = mx - (x + rw - pickerWidth(rw)), stride = stride(rw);
      int i = (int) (offset / stride);
      if (offset < 0 || offset - i * stride >= stride - 3 || i >= choices.perLine || first + i >= choices.count()) return;
      choices.press(first + i);
      if (choices instanceof PageLayout.Chips) menu.afterChange(((PageLayout.Chips) choices).switches.get(first + i));
      Gfx.click();
      menu.saveCurrent();
    }
  }

  private void extraRows(List<Row> out, InputExtra module) {
    for (Object row : module.rows()) {
      if (row instanceof String) out.add(new Heading((String) row));
      else if (row instanceof Setting) out.add(settingRow((Setting<?>) row, ((Setting<?>) row).name(), true));
      else choiceRows(out, (Choices) row);
    }
  }

  private void choiceRows(List<Row> out, Choices choices) {
    boolean folds = choices.summary() != null, searching = !query().isEmpty();
    if (folds) out.add(new Row(choices.name, "") {
      @Override float control(float x, float y, float rw, boolean hover, float mx, float my) {
        float width = pickerWidth(rw), left = x + rw - width;
        smallButton("", left, y, width, HEIGHT, itemsOpen, key(id, "picker"), mx, my);
        text(trim(choices.summary(), width - 23), left + 6, y + 4, -1);
        glyph(itemsOpen ? "chevron-down" : "chevron-right", x + rw - 13, y + 3, 9, -1);
        return width;
      }

      @Override void click(float mx, float x, float y, float rw) {
        if (mx < x + rw - pickerWidth(rw)) return;
        itemsOpen = !itemsOpen;
        foldAt = UiClock.nanos();
        Gfx.click();
      }
    });
    if (folds && !itemsOpen && !searching) return;
    for (int first = 0; first < choices.count(); first += choices.perLine) {
      Row line = new ChoiceLine(choices, first, !folds && first == 0, searching);
      if (folds) line.fresh = !searching;
      out.add(line);
    }
  }

  private final ColorPreview before = new ColorPreview(1), after = new ColorPreview(1);
  private final ColorPreview[] lookPictures = new ColorPreview[ColorGradingModule.LOOKS.length];

  /**
   * Shows Color Grading on a picture before and after, split where the mouse is, with the presets beside it.
   */
  final class Looks extends Row {
    static final float PICTURE = 236, TALL = 96, GAP = 6;
    static final int ACROSS = 4;
    final ColorGradingModule module;

    Looks(ColorGradingModule module) {
      super("Looks", "Preview presets before after");
      this.module = module;
      id = key("Color Grading", "looks");
    }

    @Override float pitch() { return TALL + 8; }

    @Override float height() { return TALL; }

    private float[] look(int i, float x, float y, float rw) {
      float left = x + PICTURE + 2 * GAP, wide = (x + rw - left - (ACROSS - 1) * GAP) / ACROSS, tall = (TALL - GAP) / 2;
      return new float[] {left + i % ACROSS * (wide + GAP), y + i / ACROSS * (tall + GAP), wide, tall};
    }

    private void picture(ColorPreview picture, float[] box, int[] values, float from, float to) {
      picture.draw(box[0] * k, box[1] * k, box[2] * k, box[3] * k, 6 * k, scale, values, from, to, a(-1));
    }

    private void tag(String s, float x, float y) {
      fill(x, y, width(s) + 10, 13, 4, 0xB80B0C10);
      text(s, x + 5, y + 3, 0xFFF2F4F8);
    }

    @Override float control(float x, float y, float rw, boolean hover, float mx, float my) { return 0; }

    @Override void draw(float x, float y, float rw, float mx, float my) {
      float[] box = {x, y, PICTURE, TALL};
      int[] values = module.values();
      boolean over = over(box, mx, my);
      float split = glide(key(id, "split"), over ? Math.max(0, Math.min(1, (mx - x) / PICTURE)) : 0.5F);
      picture(before, box, ColorGradingModule.look(0), 0, split);
      picture(after, box, values, split, 1);
      outline(x, y, PICTURE, TALL, 6, 0x2EFFFFFF);
      rect(x + PICTURE * split - 0.75F, y + 1, 1.5F, TALL - 2, 0xFFFFFFFF);
      if (split > 0.25F) tag("Before", x + 6, y + TALL - 19);
      if (split < 0.78F) tag("After", x + PICTURE - 16 - width("After"), y + TALL - 19);
      for (int i = 0; i < lookPictures.length; i++) {
        float[] b = look(i, x, y, rw);
        int[] look = ColorGradingModule.look(i);
        if (lookPictures[i] == null) lookPictures[i] = new ColorPreview(0.62F);
        picture(lookPictures[i], b, look, 0, 1);
        float t = hot(key(id, i), over(b, mx, my)), on = lit(key(id, i), java.util.Arrays.equals(look, values));
        outline(b[0], b[1], b[2], b[3], 6, mix(mix(0x2EFFFFFF, 0xA0FFFFFF, t), 0xFF619EFF, on));
        String name = T.in("look", (String) ColorGradingModule.LOOKS[i][0]);
        float wide = width(name) + 10;
        fill(b[0] + 4, b[1] + b[3] - 16, wide, 12, 4, mix(0xB80B0C10, 0xFF2F6FE0, on));
        centered(name, b[0] + 4, b[1] + b[3] - 16, wide, 12, 0xFFF2F4F8);
      }
    }

    @Override void click(float mx, float x, float y, float rw) {
      for (int i = 0; i < lookPictures.length; i++) {
        if (!over(look(i, x, y, rw), mx, pointerY)) continue;
        Gfx.click();
        module.choose(i);
        menu.saveCurrent();
        return;
      }
    }
  }

  private List<Row> moduleRows() {
    List<Row> out = new ArrayList<>();
    final ModuleMenu.Card card = menu.selected;
    if (card.nativeModule != null) {
      final AbstractHudModule m = card.nativeModule;
      if (m instanceof ColorGradingModule) out.add(new Looks((ColorGradingModule) m));
      Row enabled = new Switch("Enabled", "Turn this module on or off", m::userEnabled, () -> {
        m.enabled(!m.userEnabled());
        menu.saveCurrent();
      });
      enabled.id = card;
      out.add(enabled);
      if (m instanceof InputExtra) {
        extraRows(out, (InputExtra) m);
        return out;
      }
      PageLayout.Page page = page(m);
      if (m.hasHud()) out.add(scaleRow(m));
      // a search also looks through folded options, listed under the names of their folds
      boolean searching = !query().isEmpty();
      if (page.flat) settingRows(out, page.view, true);
      else {
        // a search lists the switches one by one, by the names it knows
        if (page.chips != null && !searching) out.add(chipLine(page.chips));
        for (Setting<?> s : page.view) {
          String chip = page.chips == null ? null : page.chips.label(s);
          if (chip != null && !searching) continue;
          Row row = settingRow(s, label(s), true);
          if (chip != null) row.found += " " + chip;
          out.add(row);
        }
      }
      for (PageLayout.Fold fold : page.folds) {
        List<Row> rows = new ArrayList<>();
        for (Setting<?> s : fold.rows) rows.add(settingRow(s, label(s), true));
        fold(out, card.name, shown(fold.name), rows, searching);
      }
      List<Row> rest = new ArrayList<>();
      if (m.hasHud()) {
        rest.add(new Value("Anchor", "The screen corner or edge the module sticks to, so it keeps its place when the window is resized",
            () -> words(m.anchor().name()), null, (r, y) -> {
              Anchor[] values = Anchor.values();
              m.anchor(values[(m.anchor().ordinal() + 1) % values.length]);
              menu.saveCurrent();
            }));
      }
      settingRows(rest, page.advanced, true);
      fold(out, card.name, "Advanced", rest, searching);
      for (Row row : out) waits(row, searching);
    } else bridgeRows(out, card.bridgeMod);
    return out;
  }

  private Row chipLine(final PageLayout.Chips chips) {
    Row row = new ChoiceLine(chips, 0, true, false);
    row.resets(() -> {
      for (Setting<?> s : chips.switches) if (ModuleMenu.changed(s)) return true;
      return false;
    }, () -> {
      for (Setting<?> s : chips.switches) {
        s.reset();
        menu.afterChange(s);
      }
      menu.saveCurrent();
    });
    return row;
  }

  /**
   * The folds opened on the pages of mods, as "mod/fold".
   *
   * <p>They stay open until the game closes.
   */
  private static final java.util.Set<String> OPEN_FOLDS = new java.util.HashSet<>();

  private void fold(List<Row> out, String mod, String name, List<Row> rows, boolean searching) {
    if (rows.isEmpty()) return;
    if (searching) {
      out.add(new Heading(name));
      out.addAll(rows);
      return;
    }
    final String key = mod + "/" + name;
    final boolean open = OPEN_FOLDS.contains(key);
    Fold fold = new Fold(name, open, () -> {
      if (!OPEN_FOLDS.remove(key)) OPEN_FOLDS.add(key);
      opened = open ? null : key;
    });
    fold.id = key;
    fold.shown = false;
    for (Row row : rows) {
      waits(row, false);
      fold.shown |= row.shown && !(row instanceof Heading);
      row.inset = 9;
      row.fresh = key.equals(opened);
    }
    out.add(fold);
    if (open) out.addAll(rows);
  }

  /**
   * The fold that was opened last, whose rows fade in.
   */
  private String opened;

  /**
   * Dim or hide the row of a setting while the option it belongs to is off.
   *
   * <p>A search shows it dimmed instead of hiding it.
   */
  private void waits(Row row, boolean searching) {
    if (!(row.id instanceof Setting)) return;
    if (((Setting<?>) row.id).name().equals("Use OLD HurtCam type")) row.shown = Boolean.TRUE.equals(((Setting<?>) row.id).get());
    List<PageLayout.Need> needs = pageNeeds.get(row.id);
    if (needs == null) return;
    for (PageLayout.Need need : needs) {
      if (need.met()) continue;
      if (need.hides && !searching) row.shown = false;
      else if (row.waits == null) row.waits = need.hint(this::parentLabel);
    }
  }

  /**
   * Returns the name of the option that a row waits for, as it is on the page.
   */
  private String parentLabel(Setting<?> s) {
    String chip = page.chips == null || !query().isEmpty() ? null : page.chips.label(s);
    return chip != null ? chip : label(s);
  }

  private AbstractHudModule pageOf;
  private List<Setting<?>> pageBasics;
  private PageLayout.Page page;
  private java.util.Map<Setting<?>, List<PageLayout.Need>> pageNeeds = java.util.Collections.emptyMap();

  /**
   * Returns the layout of a module's page.
   *
   * <p>It is only updated when the settings change, as some modules list different ones per mode.
   */
  private PageLayout.Page page(AbstractHudModule module) {
    List<Setting<?>> basics = module.basicSettings();
    if (module != pageOf || !basics.equals(pageBasics)) {
      pageOf = module;
      pageBasics = new ArrayList<>(basics);
      page = PageLayout.of(module);
      pageNeeds = PageLayout.needs(module);
    }
    return page;
  }

  private Row scaleRow(AbstractHudModule m) {
    Slider scale = new Slider("Scale", "Make the whole module bigger or smaller", m::scale, m.minScale(), m.maxScale(), (v, done) -> {
      m.scale((float) v);
      if (done) menu.saveCurrent();
    });
    scale.type = (right, rowY) -> menu.beginNumericEdit(m.scale(), v -> m.scale((float) v), boxX(right), rowY * k);
    return scale;
  }

  private static String words(String constant) {
    String s = constant.toLowerCase(Locale.ROOT).replace('_', ' ');
    return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
  }

  private boolean hasHud(ModuleMenu.Card card) {
    return card.nativeModule != null && card.nativeModule.hasHud();
  }

  private static boolean placeable(ModuleMenu.Card card) {
    return card.nativeModule != null && card.nativeModule.placeable();
  }

  private float[] backButton() {
    return new float[] {contentX, contentY + 11, 24, 24};
  }

  private float[] resetButton() {
    // it is as wide as the longer of its two words, so it does not jump when it asks to confirm
    float wide = Math.max(56, (float) Math.ceil(Math.max(width("Reset"), width("Confirm"))) + 18);
    return new float[] {contentX + fullW - wide, contentY + 13, wide, 19};
  }

  private void drawReset(float mx, float my) {
    float[] box = resetButton();
    boolean sure = armed("reset");
    smallButton(sure ? "Confirm" : "Reset", box[0], box[1], box[2], box[3], sure, "page reset", mx, my);
  }

  private float[] hudButton() {
    float wide = Math.max(68, (float) Math.ceil(width("Edit HUD")) + 18);
    return new float[] {resetButton()[0] - 6 - wide, contentY + 13, wide, 19};
  }

  private void detailsPage(float mx, float my, int wheel) {
    ModuleMenu.Card card = menu.selected;
    boolean hud = hasHud(card), on = !card.toggleable() || card.enabled();
    float[] back = backButton();
    float backHot = hot("back", over(back, mx, my));
    plate(new float[] {back[0] + 2, back[1], back[2] - 4, back[3]}, mix(0x0EFFFFFF, 0x20FFFFFF, backHot));
    glyph("chevron-left", back[0] + 5, back[1] + 5, 14, mix(0xFFA8AEBB, 0xFFFFFFFF, backHot));
    float tint = lit(card, on);
    moduleGlyph(glyphName(card), contentX + 34, contentY + 14, 18, mix(0xFFA8AEBB, 0xFF8DB8FF, tint));
    float[] reset = resetButton(), edit = hudButton();
    float titleRoom = (placeable(card) ? edit[0] : reset[0]) - contentX - 70;
    text("§l" + trim(shown(card.name), titleRoom / 1.3F), contentX + 62, contentY + 10, 1.3F, -1);
    if (placeable(card)) {
      smallButton("Edit HUD", edit[0], edit[1], edit[2], edit[3], false, "page edit", mx, my);
    }
    drawReset(mx, my);
    String about = card.serverBlocked() ? "Disabled by the server" : Glyphs.of(glyphName(card)).about;
    text(trim(about, titleRoom), contentX + 62, contentY + 26, card.serverBlocked() ? DANGER : 0xFFA8AEBB);
    rect(contentX, contentY + 45, fullW, 1, 0x14FFFFFF);
    float rw = fullW - (hud ? SIDE + 30 : 0);
    rows(moduleRows(), contentX, contentY + 52, rw, contentY + 47, panelY + panelH - MARGIN, mx, my, wheel);
    if (hud) side(card, on);
  }

  private float[] sideBox() {
    return new float[] {contentX + fullW - SIDE, contentY + 56, SIDE, 96};
  }

  /**
   * Draw the preview column of a HUD module's page, with the module as it looks now and whether it is on.
   */
  private void side(ModuleMenu.Card card, boolean on) {
    float[] box = sideBox();
    rect(box[0] - 12, contentY + 46, 1, panelY + panelH - contentY - 46 - MARGIN, 0x14FFFFFF);
    fill(box[0], box[1], box[2], box[3], 8, 0xFF0F1115);
    outline(box[0], box[1], box[2], box[3], 8, 0x14FFFFFF);
    float tint = lit(card, on);
    boolean drawn = fade >= 0.95F && preview(card, box);
    // the same preview is dimmed if the module is off
    if (drawn && tint < 1) fill(box[0] + 1, box[1] + 1, box[2] - 2, box[3] - 2, 7, mix(0x960F1115, 0x000F1115, tint));
    if (!drawn) {
      fill(box[0] + box[2] / 2 - 20, box[1] + box[3] / 2 - 20, 40, 40, 11, mix(0x0EFFFFFF, 0x294F8DFF, tint));
      moduleGlyph(glyphName(card), box[0] + box[2] / 2 - 11, box[1] + box[3] / 2 - 11, 22, mix(0xFFA8AEBB, 0xFF8DB8FF, tint));
    }
    float y = box[1] + box[3] + 10;
    centered(trim(on ? "Preview" : "Preview (mod is off)", box[2]), box[0], y - 4, box[2], 12, HEADING);
  }

  /**
   * Draw the module as it looks now, scaled into the preview box. Only works for HUD modules that are on.
   */
  private boolean preview(ModuleMenu.Card card, float[] box) {
    AbstractHudModule m = card.nativeModule;
    if (m == null || !m.hasHud()) return false;
    try {
      float bw = m.width(), bh = m.height();
      if (bw <= 0 || bh <= 0) return false;
      bw = steadyWidth(card.name, bw, bh);
      bh = previewH;
      float gw = (box[2] - 20) * k, gh = (box[3] - 20) * k;
      float size = Math.min(2, Math.min(gw / bw, gh / bh));
      float x = (box[0] + box[2] / 2) * k - bw * size / 2, y = (box[1] + box[3] / 2) * k - bh * size / 2;
      clip(box[0] + 1, box[1] + 1, box[2] - 2, box[3] - 2);
      try {
        m.renderPreview(x, y, size);
      } finally {
        unclip();
      }
      return true;
    } catch (Throwable error) {
      Sui.reportOnce("module preview " + card.name, error);
      return false;
    }
  }

  private String previewName;
  private float previewW, previewH;
  private long previewShrunk;

  /**
   * The box the preview is fitted to.
   *
   * <p>Live text such as an FPS count changes the width every frame, which would make the preview jump. The box grows at
   * once, and only shrinks after the module has been smaller for a second.
   */
  private float steadyWidth(String name, float bw, float bh) {
    long now = System.currentTimeMillis();
    if (!name.equals(previewName) || bw > previewW || bh > previewH) {
      if (!name.equals(previewName)) previewW = previewH = 0;
      previewName = name;
      previewW = Math.max(previewW, bw);
      previewH = Math.max(previewH, bh);
      previewShrunk = 0;
    } else if (bw < previewW || bh < previewH) {
      if (previewShrunk == 0) previewShrunk = now;
      else if (now - previewShrunk > 1000) {
        previewW = bw;
        previewH = bh;
        previewShrunk = 0;
      }
    } else previewShrunk = 0;
    return previewW;
  }

  private int[] settingsTabs() {
    List<Integer> out = new ArrayList<>();
    for (int tab : TAB_ORDER) if (tab < ModuleMenu.SETTINGS_TABS.length && ModuleMenu.tabShown(tab)) out.add(tab);
    int[] tabs = new int[out.size()];
    for (int i = 0; i < tabs.length; i++) tabs[i] = out.get(i);
    return tabs;
  }

  /**
   * The Controls tab, with every key a module listens for followed by the keys of other mods.
   *
   * <p>Built once per visit.
   */
  private List<Row> controls;

  private List<Row> controlRows() {
    if (controls != null) return controls;
    List<Row> out = new ArrayList<>();
    for (AbstractHudModule m : Sui.hud().modules()) {
      if (m instanceof dev.sui.feature.FeatureModule && !((dev.sui.feature.FeatureModule) m).visible()) continue;
      boolean headed = false;
      for (Setting<?> s : m.settings()) {
        if (!(s instanceof Setting.Key)) continue;
        if (!headed) out.add(new Heading(shown(m.name())));
        headed = true;
        out.add(settingRow(s, shown(s.name()), true));
      }
    }
    for (ModuleMenu.Card card : menu.allCards) if (card.bridgeMod != null && card.bridgeMod.id.equals("keys:all")) bridgeRows(out, card.bridgeMod);
    if (out.isEmpty()) out.add(new Note("No keys to set here"));
    return controls = out;
  }

  private List<Row> settingsRows() {
    if (menu.globalSettings == null) menu.globalSettings = menu.buildGlobalSettings();
    List<Row> out = new ArrayList<>();
    if (menu.settingsTab == 0) {
      out.add(new Heading("Presets"));
      final String active = dev.sui.config.StylePresets.active();
      for (final String name : menu.presetNames) {
        final String id = "preset:" + name;
        out.add(new Buttons(name.equals("Dark") || name.equals("Light") ? name : T.raw(name), "Use this look on every HUD module", name.equals(active),
            new String[] {name.equals(active) ? "Active" : "Use", "Rename", armed(id) ? "Confirm" : "Delete"},
            new Runnable[] {() -> menu.applyPreset(name), () -> menu.beginPresetEdit(name, true), () -> {
              if (confirm(id)) menu.deletePreset(name);
            }}));
      }
      out.add(new Value("Save current look as preset", "Save the style below as a new preset", () -> "Save", null,
          (r, y) -> menu.beginPresetEdit(null, false)));
    }
    if (menu.settingsTab == 4) out.addAll(controlRows());
    // the groups on the Style tab name what their options act on, so they keep their headings
    if (menu.settingsTab == 0) settingRows(out, menu.globalSettings, false);
    else globalRows(out);
    return out;
  }

  private void settingsPage(float mx, float my, int wheel) {
    float chipX = contentX;
    for (int tab : settingsTabs()) {
      String label = ModuleMenu.SETTINGS_TABS[tab];
      float[] box = {chipX, contentY + 10, chipWidth(label), 24};
      float t = hot(key("chip", label), over(box, mx, my)), on = lit(key("chip", label), menu.settingsTab == tab);
      plate(box, mix(mix(CLEAR, 0xFF20242C, t), 0xFF1C3458, on));
      label(label, box, mix(mix(0xFFAFB9CC, -1, t), 0xFFA9CEFF, on));
      chipX += box[2] + 3;
    }
    drawReset(mx, my);
    rows(settingsRows(), contentX, contentY + 43, fullW, contentY + 40, panelY + panelH - MARGIN, mx, my, wheel);
  }

  /**
   * A profile as a tile like the ones on the Mods page, with its buttons at the right.
   */
  final class ProfileTile extends Buttons {
    ProfileTile(String label, String tip, boolean active, String[] labels, Runnable[] actions) {
      super(label, tip, active, labels, actions);
    }

    @Override float pitch() {
      return TILE_HEIGHT + TILE_GAP;
    }

    @Override float height() {
      return TILE_HEIGHT;
    }

    @Override void draw(float x, float y, float rw, float mx, float my) {
      float t = hot(id, inside(x, y, rw, TILE_HEIGHT, mx, my));
      fill(x, y, rw, TILE_HEIGHT, 6, mix(0xFF191D24, 0xFF202630, t));
      outline(x, y, rw, TILE_HEIGHT, 6, active ? 0xFF2F5FB8 : mix(0xFF262C37, 0xFF495369, t));
      float room = rw - control(x, y + (TILE_HEIGHT - HEIGHT) / 2, rw - 12, false, mx, my) - 30;
      if (active) {
        room -= width("In use") + 18;
        left("In use", x + 12 + room + 14, y + TILE_HEIGHT / 2, 0xFF8DB8FF);
      }
      text(trim("§l" + label, room / 1.1F), x + 12, y + 8, 1.1F, 0xFFEEF2FA);
      text(trim(tip, room), x + 12, y + 22, 0xFFAAB3C2);
    }

    @Override void click(float mx, float x, float y, float rw) {
      super.click(mx, x, y, rw - 12);
    }
  }

  private List<Row> profileRows() {
    List<Row> out = new ArrayList<>();
    for (final String name : profileList()) {
      boolean active = name.equals(menu.activeProfile);
      final String id = "profile:" + name;
      if (name.equals("Default") && active)
        out.add(new ProfileTile(profileName(name), "The layout and settings you start with", true,
            new String[] {armed("restoreDefault") ? "Confirm" : "Reset to default"}, new Runnable[] {() -> {
              if (confirm("restoreDefault")) { menu.restoreDefault(); controls = null; }
            }}));
      else if (name.equals("Default"))
        out.add(new ProfileTile(profileName(name), "The layout and settings you start with", false, new String[] {"Use"},
            new Runnable[] {() -> useProfile(name)}));
      else if (active)
        out.add(new ProfileTile(profileName(name), "A saved layout and settings", true, new String[] {"Rename", armed(id) ? "Confirm" : "Delete"},
            new Runnable[] {() -> menu.beginProfileEdit(name, true), () -> {
              if (confirm(id)) menu.deleteProfile(name);
            }}));
      else
        out.add(new ProfileTile(profileName(name), "A saved layout and settings", false, new String[] {"Use", "Rename", armed(id) ? "Confirm" : "Delete"},
            new Runnable[] {() -> useProfile(name), () -> menu.beginProfileEdit(name, true), () -> {
              if (confirm(id)) menu.deleteProfile(name);
            }}));
    }
    out.add(new ProfileTile("New profile", "Saves a copy of your current layout and settings", false, new String[] {"Create"},
        new Runnable[] {() -> menu.beginProfileEdit(null, false)}));
    return out;
  }

  private void profilesPage(float mx, float my, int wheel) {
    text("§lProfiles", contentX, contentY + 14, 1.3F, -1);
    rows(profileRows(), contentX, contentY + 38, fullW, contentY + 36, panelY + panelH - MARGIN, mx, my, wheel);
  }

  /**
   * Draw a tooltip.
   *
   * <p>This is only for what is not already on screen, such as a cut-off text or a key that is used twice. It waits a
   * moment, fades in beside the mouse and starts over when the mouse moves to something else.
   */
  private void tooltip(String s, float mx, float my) {
    if (!s.equals(tipShown)) {
      tipShown = s;
      tipAt = began;
    }
    if (s.isEmpty()) return;
    float appear = Math.max(0, Math.min(1, ((now - tipAt) / 1.0e9F - TIP_DELAY) / TIP_FADE));
    if (appear <= 0) return;
    float maxW = 190;
    List<String> lines = T.wrap(T.t(s), maxW, this::width);
    float step = T.dense() ? 14 : 12;
    float tw = 0;
    for (String l : lines) tw = Math.max(tw, width(l));
    float th = lines.size() * step + 8;
    float x = Math.min(mx + 12, w - tw - 14), y = my + 14 + th > h - 4 ? my - th - 6 : my + 14;
    float keep = fade;
    fade = keep * appear;
    fill(x, y, tw + 12, th, 5, 0xF50B0C10);
    outline(x, y, tw + 12, th, 5, 0x24FFFFFF);
    if (lines.size() == 1) centered(lines.get(0), x, y, tw + 12, th, 0xFFF2F4F8);
    else for (int i = 0; i < lines.size(); i++) left(lines.get(i), x + 6, y + 4 + (i + 0.5F) * step, 0xFFF2F4F8);
    fade = keep;
  }

  /**
   * Returns the box on a row that a number, text or color is typed into.
   */
  private float[] valueBoxAt() {
    editBox[0] = menu.editX / k;
    editBox[1] = menu.editY / k - 1;
    editBox[2] = 112;
    editBox[3] = 17;
    return editBox;
  }

  private void valueBox() {
    float[] b = valueBoxAt();
    fill(b[0], b[1], b[2], b[3], 4, 0xFF0B0C10);
    outline(b[0], b[1], b[2], b[3], 4, 0xFF4F8DFF);
    input(menu.editField, b[0] + 6, b[1] + b[3] / 2, b[2] - 12, "");
  }

  /**
   * Whether a point in GUI units is on the open value box.
   */
  boolean overValueBox(int guiX, int guiY) {
    layout(menu.width, menu.height);
    return menu.editField != null && over(valueBoxAt(), guiX / k, guiY / k);
  }

  private float[] modalBox() {
    float mw = 228, mh = 102;
    return new float[] {Math.round((w - mw) / 2), Math.round((h - mh) / 2), mw, mh};
  }

  private float[] modalButton(boolean save) {
    float[] m = modalBox();
    float wide = Math.max(62, (float) Math.ceil(Math.max(width("Cancel"), width("Save"))) + 18);
    return new float[] {m[0] + m[2] - 14 - wide - (save ? 0 : wide + 6), m[1] + m[3] - 30, wide, 18};
  }

  /**
   * Returns an error from the profile files in the words a player would use.
   */
  private static String plain(String error) {
    if (error.contains("filename-safe")) return "Use 3 to 40 letters, numbers, spaces, - or _";
    if (error.contains("already exists")) return "That name is taken";
    if (error.contains("does not allow")) return "That name is not allowed";
    return error;
  }

  /**
   * Draw the box for the name of a new or renamed profile or preset.
   */
  private void modal(float mx, float my) {
    float arrive = settle(since(modalAt, now, POP)), keep = fade;
    fade = keep * arrive;
    rect(0, 0, w, h, 0x8C08090C);
    float[] m = modalBox();
    float y = m[1] + snap((1 - arrive) * 5);
    fill(m[0], y, m[2], m[3], 10, 0xFF14161B);
    outline(m[0], y, m[2], m[3], 10, 0x24FFFFFF);
    String title = menu.presetModal ? (menu.renameProfile ? "Rename preset" : "Save preset") : menu.renameProfile ? "Rename profile" : "New profile";
    text(trim("§l" + title, m[2] - 28), m[0] + 14, y + 13, -1);
    fill(m[0] + 14, y + 31, m[2] - 28, 21, 5, 0xFF0B0C10);
    outline(m[0] + 14, y + 31, m[2] - 28, 21, 5, 0xFF4F8DFF);
    input(menu.profileField, m[0] + 21, y + 41.5F, m[2] - 42, "Name");
    boolean failed = !menu.profileError.isEmpty();
    text(trim(failed ? plain(menu.profileError) : "Enter saves, Esc cancels", m[2] - 28), m[0] + 14, y + 57, 0.85F, failed ? DANGER : 0xFF727987);
    float[] cancel = modalButton(false), save = modalButton(true);
    float lift = y - m[1];
    button("Cancel", null, cancel[0], cancel[1] + lift, cancel[2], cancel[3], "modal cancel", over(cancel, mx, my), 0);
    button("Save", null, save[0], save[1] + lift, save[2], save[3], "modal save", over(save, mx, my), 2);
    fade = keep;
  }

  private static final float PAL_W = 164, PAL_H = 156;
  private float palRight, palRow;
  private long palAt;
  private boolean alphaDrag;

  private void openPalette(Setting.Color target, float right, float rowY) {
    palRight = right;
    palRow = rowY;
    palAt = UiClock.nanos();
    menu.paletteTarget = target;
  }

  private float[] paletteBox() {
    float x = Math.max(panelX + 8, Math.min(panelX + panelW - PAL_W - 8, palRight - PAL_W));
    float below = palRow + HEIGHT + 3;
    float y = below + PAL_H <= panelY + panelH - 6 ? below : Math.max(panelY + 6, palRow - PAL_H - 3);
    return new float[] {x, y, PAL_W, PAL_H};
  }

  private float[] paletteCell(int index, boolean recent) {
    float[] b = paletteBox();
    return new float[] {b[0] + 8 + index % 8 * 19, b[1] + (recent ? 94 : 22 + index / 8 * 19), 15, 15};
  }

  private float[] alphaTrack() {
    float[] b = paletteBox();
    return new float[] {b[0] + 54, b[1] + 114, PAL_W - 54 - 8 - 30, 14};
  }

  private float[] hexBox() {
    float[] b = paletteBox();
    return new float[] {b[0] + 8, b[1] + 133, PAL_W - 16, 16};
  }

  private void palette(float mx, float my) {
    Setting.Color target = menu.paletteTarget;
    float arrive = settle(since(palAt, now, POP)), keep = fade;
    fade = keep * arrive;
    float[] b = paletteBox();
    Gfx.push();
    Gfx.translate(0, snap((1 - arrive) * 4) * k);
    try {
      fill(b[0], b[1], b[2], b[3], 8, 0xFF14161B);
      outline(b[0], b[1], b[2], b[3], 8, 0x38FFFFFF);
      text("§lColors", b[0] + 8, b[1] + 8, 0.9F, 0xFFDDE1E8);
      int current = target.get();
      for (int i = 0; i < ModuleMenu.PALETTE.length; i++) {
        float[] c = paletteCell(i, false);
        boolean chosen = (ModuleMenu.PALETTE[i] & 0xFFFFFF) == (current & 0xFFFFFF);
        float t = hot(key("palette", i), over(c, mx, my));
        fill(c[0], c[1], c[2], c[3], 4, ModuleMenu.PALETTE[i]);
        outline(c[0], c[1], c[2], c[3], 4, chosen ? 0xFFFFFFFF : mix(0x24FFFFFF, 0xD0FFFFFF, t));
      }
      text("§lRecent", b[0] + 8, b[1] + 81, 0.9F, 0xFFDDE1E8);
      List<Integer> recent = dev.sui.config.GlobalOptions.recentColors;
      for (int i = 0; i < 8; i++) {
        float[] c = paletteCell(i, true);
        if (i < recent.size()) {
          float t = hot(key("recent", i), over(c, mx, my));
          fill(c[0], c[1], c[2], c[3], 4, recent.get(i) | 0xFF000000);
          outline(c[0], c[1], c[2], c[3], 4, mix(0x24FFFFFF, 0xD0FFFFFF, t));
        } else fill(c[0], c[1], c[2], c[3], 4, 0xFF1B1E25);
      }
      float[] track = alphaTrack();
      float amount = (current >>> 24) / 255F, middle = track[1] + track[3] / 2;
      left("Opacity", b[0] + 8, middle, 0xFFDDE1E8);
      fill(track[0], middle - 1.5F, track[2], 3, 1.5F, 0x24FFFFFF);
      if (amount > 0.001F) fill(track[0], middle - 1.5F, Math.max(3, track[2] * amount), 3, 1.5F, 0xFF4F8DFF);
      float grip = hot("palette alpha", alphaDrag || inside(track[0] - 4, track[1], track[2] + 8, track[3], mx, my));
      fill(track[0] + track[2] * amount - 2.5F - grip * 0.5F, middle - 4.5F - grip * 0.5F, 5 + grip, 9 + grip, 2, -1);
      String percent = T.percent(Integer.toString(Math.round(amount * 100)));
      left(percent, b[0] + b[2] - 8 - width(percent), middle, 0xFFA8AEBB);
      float[] hex = hexBox();
      float typing = hot("palette hex", over(hex, mx, my));
      fill(hex[0], hex[1], hex[2], hex[3], 4, mix(0xFF1B1E25, 0xFF262A33, typing));
      outline(hex[0], hex[1], hex[2], hex[3], 4, mix(0x1AFFFFFF, 0x38FFFFFF, typing));
      String code = String.format("#%08X", current);
      left(trim("Type a color", hex[2] - 18 - width(code)), hex[0] + 6, hex[1] + hex[3] / 2, mix(0xFFDDE1E8, 0xFFFFFFFF, typing));
      left(code, hex[0] + hex[2] - 6 - width(code), hex[1] + hex[3] / 2, 0xFFA8AEBB);
    } finally {
      Gfx.pop();
      fade = keep;
    }
  }

  /**
   * Handle a click while the palette is open.
   *
   * <p>This picks a color, drags the opacity or types a value. A click outside closes it.
   */
  void paletteClick(int guiX, int guiY, int button) {
    layout(menu.width, menu.height);
    float mx = guiX / k, my = guiY / k;
    Setting.Color target = menu.paletteTarget;
    if (button != 0 || !over(paletteBox(), mx, my)) {
      menu.paletteTarget = null;
      return;
    }
    int current = target.get(), alpha = current >>> 24 == 0 ? 255 : current >>> 24;
    for (int i = 0; i < ModuleMenu.PALETTE.length; i++)
      if (over(paletteCell(i, false), mx, my)) {
        Gfx.click();
        menu.setPaletteColor(alpha << 24 | ModuleMenu.PALETTE[i] & 0xFFFFFF, true);
        return;
      }
    List<Integer> recent = dev.sui.config.GlobalOptions.recentColors;
    for (int i = 0; i < Math.min(8, recent.size()); i++)
      if (over(paletteCell(i, true), mx, my)) {
        Gfx.click();
        menu.setPaletteColor(alpha << 24 | recent.get(i) & 0xFFFFFF, false);
        return;
      }
    if (over(hexBox(), mx, my)) {
      Gfx.click();
      menu.paletteTarget = null;
      menu.beginColorEdit(target, target.get(), boxX(palRight), palRow * k);
      return;
    }
    float[] track = alphaTrack();
    if (inside(track[0] - 4, track[1], track[2] + 8, track[3], mx, my)) {
      alphaDrag = true;
      alpha(mx);
    }
  }

  /**
   * Set the opacity from the mouse.
   *
   * <p>The profile is saved once the mouse is released.
   */
  private void alpha(float mx) {
    Setting.Color target = menu.paletteTarget;
    float[] track = alphaTrack();
    int value = Math.max(0, Math.min(255, Math.round((mx - track[0]) / track[2] * 255)));
    target.set(value << 24 | target.get() & 0xFFFFFF);
    menu.afterChange(target);
  }

  /**
   * Handle a click while the name box is open.
   *
   * <p>A click outside cancels.
   */
  void modalClick(int guiX, int guiY, int button) {
    layout(menu.width, menu.height);
    float mx = guiX / k, my = guiY / k;
    if (button != 0) return;
    if (over(modalButton(true), mx, my)) {
      Gfx.click();
      menu.commitProfileEdit();
    } else if (over(modalButton(false), mx, my) || !over(modalBox(), mx, my)) {
      Gfx.click();
      menu.cancelProfileEdit();
    }
  }

  static final float STAGE = 212;
  private static final int WEAR = 11, MODEL = 12, RENAME = 13, FAVORITE = 14, DELETE = 15;
  private static final int SHELF = 4;
  private final SapphireCosmetics.Camera camera = new SapphireCosmetics.Camera();
  private boolean capeRoom, skinsChecked, renaming, dragging, capeTried;
  private SapphireCosmetics.Item capePicked;
  private dev.sui.skinchanger.SkinLibrary.Saved skinPicked;
  private GuiTextField skinAdd, skinName;
  private final float[] shelfScroll = new float[2];
  private int pressedAction, dragPixelX, dragPixelY;
  private long clickedAt;

  private float stageX() { return panelX + MARGIN; }
  private float stageY() { return panelY + HEADER + MARGIN; }
  private float stageH() { return Math.max(60, panelH - HEADER - 2 * MARGIN); }
  private float roomX() { return stageX() + STAGE + 14; }
  private float roomW() { return panelX + panelW - MARGIN - roomX(); }
  private float footY() { return stageY() + stageH() - 21; }
  private float shelfY() { return stageY() + 33; }
  private float shelfH() { return footY() - 9 - shelfY(); }
  private float itemW() { return (roomW() - 6 * (SHELF - 1)) / SHELF; }
  private float itemH() { return itemW() + 8; }

  /**
   * The current width of the skin search.
   *
   * <p>It is a square with a magnifying glass until it is clicked, and hidden on the Cape side.
   */
  private float searchW;

  private void searchWidth() {
    boolean open = skinAdd != null && skinAdd.isFocused();
    float shown = glide("skin add shown", capeRoom ? 0 : 1);
    searchW = shown * (24 + (roomW() * 0.48F - 24) * glide("skin add open", open ? 1 : 0));
  }

  /**
   * Returns the box of the Skin or Cape tab, which share the row up to the search.
   */
  private float[] roomTab(int index) {
    float wide = (roomW() - searchW - 6 * Math.min(1, searchW / 24) - 3) / 2;
    return new float[] {roomX() + index * (wide + 3), stageY(), wide, 24};
  }

  private float[] skinAddBox() {
    return new float[] {roomX() + roomW() - searchW, stageY(), searchW, 24};
  }

  private float[] shelfItem(int index) {
    return new float[] {roomX() + index % SHELF * (itemW() + 6),
        shelfY() + index / SHELF * (itemH() + 6) - shelfScroll[capeRoom ? 1 : 0], itemW(), itemH()};
  }

  private float[] wardrobeButton(int action) {
    if (action == WEAR) {
      float w = width("§lApply") + 26;
      return new float[] {roomX() + roomW() - w, footY(), w, 21};
    }
    float[] menu = skinMenuBox();
    return new float[] {menu[0] + 4, menu[1] + 4 + (action - MODEL) * 18, menu[2] - 8, 17};
  }

  /**
   * Whether the list behind the three dots on a skin's card is open.
   */
  private boolean skinMenu;

  private float[] skinDots(float[] card) {
    return new float[] {card[0] + card[2] - 20, card[1] + 3, 17, 13};
  }

  private float[] skinMenuBox() {
    float[] dots = skinDots(shelfItem(Math.max(0, dev.sui.skinchanger.SkinLibrary.skins().indexOf(pickedSkin()))));
    float w = 84;
    for (String name : new String[] {"Use wide arms", "Use slim arms", "Rename", "Unfavorite", "Favorite", "Delete"}) w = Math.max(w, (float) Math.ceil(width(name)) + 22);
    float h = 7 + (pickedSkin() == dev.sui.skinchanger.SkinLibrary.equipped() ? 3 : 4) * 18;
    float x = Math.min(dots[0], roomX() + roomW() - w), y = dots[1] + dots[3] + 2;
    return new float[] {x, Math.min(y, panelY + panelH - MARGIN - h), w, h};
  }

  private void drawSkinMenu(float mx, float my) {
    dev.sui.skinchanger.SkinLibrary.Saved skin = pickedSkin();
    float[] b = skinMenuBox();
    fill(b[0], b[1], b[2], b[3], 7, 0xFF1B2029);
    outline(b[0], b[1], b[2], b[3], 7, 0x1CFFFFFF);
    String[] names = {skin.slim ? "Use wide arms" : "Use slim arms", "Rename", skin.favorite ? "Unfavorite" : "Favorite", "Delete"};
    for (int action = MODEL; action <= DELETE; action++) {
      if (action == DELETE && skin == dev.sui.skinchanger.SkinLibrary.equipped()) continue;
      float[] a = wardrobeButton(action);
      float t = hot(key("skin", action), over(a, mx, my));
      fill(a[0], a[1], a[2], a[3], 4, mix(CLEAR, 0x14FFFFFF, t));
      left(names[action - MODEL], a[0] + 7, a[1] + a[3] / 2, action == DELETE ? DANGER : mix(0xFFDDE1E8, -1, t));
    }
  }

  /**
   * Whether the player is in a world.
   *
   * <p>Skins and capes belong to the account, so they can only be changed from the main menu.
   */
  private static boolean inGame() { return Minecraft.getMinecraft().theWorld != null; }

  private boolean overStage(float mx, float my) { return inside(stageX(), stageY(), STAGE, stageH(), mx, my); }

  private boolean overShelf(float mx, float my) { return inside(roomX(), shelfY(), roomW(), shelfH(), mx, my); }

  private dev.sui.skinchanger.SkinLibrary.Saved pickedSkin() {
    List<dev.sui.skinchanger.SkinLibrary.Saved> skins = dev.sui.skinchanger.SkinLibrary.skins();
    if (skinPicked != null && skins.contains(skinPicked)) return skinPicked;
    return dev.sui.skinchanger.SkinLibrary.equipped();
  }

  private SapphireCosmetics.Item pickedCape() { return capeTried ? capePicked : SapphireCosmetics.worn(); }

  private boolean skinChanged() {
    dev.sui.skinchanger.SkinLibrary.Saved picked = pickedSkin();
    return picked != null && picked != dev.sui.skinchanger.SkinLibrary.equipped();
  }

  private boolean capeChanged() { return pickedCape() != SapphireCosmetics.worn(); }

  private int shelfCount() {
    return capeRoom ? SapphireCosmetics.capes().size() + 1 : dev.sui.skinchanger.SkinLibrary.skins().size();
  }

  private float maxShelfScroll() {
    return Math.max(0, (shelfCount() + SHELF - 1) / SHELF * (itemH() + 6) - 6 - shelfH());
  }

  private GuiTextField skinField(boolean name) {
    if (name) return skinName == null ? skinName = menu.textField(32) : skinName;
    return skinAdd == null ? skinAdd = menu.textField(400) : skinAdd;
  }

  /**
   * Returns the text, cut with an ellipsis if it does not fit in {@code room}.
   */
  private String fit(String s, float room, float size) {
    s = T.t(s);
    if (width(s, size) <= room) return s;
    while (s.length() > 1 && width(s + "...", size) > room) s = s.substring(0, s.length() - 1);
    return s + "...";
  }

  private void middle(String s, float x, float room, float y, float size, int color) {
    text(s, x + (room - width(s, size)) / 2, y, size, color);
  }

  private void wardrobePage(float mx, float my, int wheel) {
    boolean locked = inGame();
    if (locked || capeRoom || pickedSkin() == null) skinMenu = false;
    float menuX = mx, menuY = my;
    if (skinMenu) mx = my = -1000;
    if (!skinsChecked && !locked) {
      skinsChecked = true;
      SapphireCosmetics.refresh();
    }
    if (wheel != 0 && overStage(mx, my)) camera.zoom(wheel);
    int room = capeRoom ? 1 : 0;
    if (wheel != 0 && skinMenu) skinMenu = false;
    if (wheel != 0 && !locked && overShelf(mx, my)) shelfScroll[room] += wheel > 0 ? -24 : 24;
    shelfScroll[room] = Math.max(0, Math.min(locked ? 0 : maxShelfScroll(), shelfScroll[room]));
    stage(mx, my, locked);
    if (locked) {
      float middle = stageY() + stageH() / 2;
      Soft.gem((roomX() + roomW() / 2) * k, (middle - 34) * k, 13 * k, 0, a(0xFF4F8DFF), devicePx());
      middle("§lYou're in-game", roomX(), roomW(), middle - 8, 1.4F, -1);
      middle("Change your skin and cape from the main menu.", roomX(), roomW(), middle + 14, 1, 0xFFB3BAC8);
      return;
    }
    searchWidth();
    for (int i = 0; i < 2; i++) {
      float[] a = roomTab(i);
      boolean active = i == room;
      float t = hot(key("room", i), over(a, mx, my)), on = lit(key("room", i), active);
      plate(a, mix(mix(CLEAR, 0xFF20242C, t), 0xFF1C3458, on));
      label(i == 0 ? "Skin" : "Cape", a, mix(mix(0xFFAFB9CC, -1, t), 0xFFA9CEFF, on));
    }
    if (searchW > 1) {
      float[] add = skinAddBox();
      GuiTextField field = skinField(false);
      boolean over = over(add, mx, my);
      float t = hot("skin add", over || field.isFocused()), on = lit("skin add on", field.isFocused()), keep = fade;
      fade *= Math.min(1, searchW / 24);
      fill(add[0], add[1], add[2], add[3], 6, mix(0xFF14181F, 0xFF1D222B, t * (1 - on)));
      outline(add[0], add[1], add[2], add[3], 6, mix(mix(0xFF2B323F, 0xFF495369, t), 0xFF4F8DFF, on));
      glyph("search", add[0] + 5.5F, add[1] + 5.5F, 13, mix(0xFFA8AEBB, -1, t));
      float space = add[2] - 31;
      if (space > 30) {
        // the words appear as the box opens
        fade *= Math.min(1, (space - 30) / 50);
        if (field.getText().isEmpty()) left(trim("Username, link or file", space), add[0] + 25, add[1] + 12, 0xFF8D98AA);
        input(field, add[0] + 25, add[1] + 12, space, "");
      }
      fade = keep;
      if (over && !field.isFocused()) hint = "Add a skin";
    }
    shelf(mx, my);
    foot(mx, my);
    if (skinMenu) drawSkinMenu(menuX, menuY);
  }

  /**
   * What the player on the stage wears.
   */
  private final class Look {
    final dev.sui.skinchanger.SkinLibrary.Saved skin = pickedSkin();
    final boolean slim = skin != null && skin.slim;
    final SapphireCosmetics.Item cape = pickedCape();

    void draw(float x, float y, float w, float h, float yaw, float step) {
      Gfx.player(x, y, w, h, yaw, camera.pitch, camera.zoom, step, cape == null ? null : cape.texture,
          skin == null ? Gfx.ownSkin() : dev.sui.skinchanger.OwnSkin.texture(skin.url, slim), slim, fade);
    }
  }

  /**
   * The look that is being replaced.
   */
  private Look previous;

  /**
   * When the look last changed, when Apply was pressed (0 if nothing is being applied) and when that last succeeded.
   */
  private long swappedAt, applyAt, appliedAt;
  private float applyRoll;

  private Look look() {
    return new Look();
  }

  /**
   * Start the change from {@code before} to what is picked now.
   */
  private void changed(Look before) {
    if (before.skin == pickedSkin() && before.cape == pickedCape() && (before.skin == null || before.slim == before.skin.slim)) return;
    previous = before;
    swappedAt = UiClock.nanos();
  }

  /**
   * Returns the progress of a motion of {@code seconds} that began at {@code start}, from 0 to 1.
   *
   * <p>One that never began is over.
   */
  private float since(long start, float seconds) {
    return start == 0 ? 1 : Math.max(0, Math.min(1, (now - start) / 1.0E9F / seconds));
  }

  private static float glide(float t) {
    return t * t * (3 - 2 * t);
  }

  /**
   * Draw a line of light with its glow across the stage.
   */
  private void light(float y, float strength) {
    int glow = Math.round(70 * strength) << 24 | 0x4F8DFF;
    shade(stageX() + 1, y - 26, STAGE - 2, 26, 0x004F8DFF, glow);
    shade(stageX() + 1, y, STAGE - 2, 10, glow, 0x004F8DFF);
    rect(stageX() + 1, y, STAGE - 2, px, Math.round(230 * strength) << 24 | 0xBBD4FF);
  }

  /**
   * Draw the Apply button.
   *
   * <p>It is a large switch while it works. The square rolls from end to end, and lands beside "Applied" as a lit gem once
   * the look is on.
   */
  private void applyButton(float mx, float my, boolean changed, boolean busy) {
    float[] b = wardrobeButton(WEAR);
    if (applyAt != 0 && since(applyAt, 0.5F) >= 1 && !busy) {
      boolean said = !dev.sui.skinchanger.SkinLibrary.status().isEmpty() && !dev.sui.skinchanger.SkinLibrary.statusError();
      if (!changed || said) appliedAt = now;
      applyAt = 0;
    }
    float grow = applyAt == 0 && !changed && since(appliedAt, 2.2F) < 1 ? glide(Math.min(since(appliedAt, 0.3F), (1 - since(appliedAt, 2.2F)) * 9)) * applyGrowth() : 0;
    b[0] -= grow;
    b[2] += grow;
    float half = b[3] * 0.235F, middle = b[1] + b[3] / 2, done = since(appliedAt, 2.2F);
    if (applyAt != 0) {
      float turn = (now - applyAt) / 0.5E9F, way = turn % 2;
      applyRoll = glide(way > 1 ? 2 - way : way);
      fill(b[0], b[1], b[2], b[3], 6, 0xFF132A57);
      outline(b[0], b[1], b[2], b[3], 6, 0xFF2F5FB8);
      Soft.gem((b[0] + b[3] / 2 + (b[2] - b[3]) * applyRoll) * k, middle * k, half * k, half * 0.4F * k, 135 * (applyRoll - 1), a(0xFF6FA3FF), devicePx());
      return;
    }
    if (done < 1 && !changed) {
      float land = glide(since(appliedAt, 0.32F)), flash = 1 - since(appliedAt, 0.6F), ring = since(appliedAt, 0.5F);
      float from = b[0] + b[3] / 2 + (b[2] - b[3]) * applyRoll, group = 2 * half + 7 + width("§lApplied");
      float to = b[0] + (b[2] - group) / 2 + half;
      fill(b[0], b[1], b[2], b[3], 6, mix(0xFF132A57, 0xFF4F8DFF, flash));
      outline(b[0], b[1], b[2], b[3], 6, mix(0xFF2F5FB8, 0xFFBBD4FF, flash));
      if (ring < 1) {
        float out = 7 * (1 - (1 - ring) * (1 - ring));
        outline(b[0] - out, b[1] - out, b[2] + 2 * out, b[3] + 2 * out, 6 + out, Math.round(170 * (1 - ring)) << 24 | 0x4F8DFF);
      }
      // it rolls back to its place and comes to rest on its tip
      float angle = 135 * (applyRoll - 1) * (1 - land) - 90 * land;
      Soft.gem((from + (to - from) * land) * k, middle * k, half * k, half * 0.4F * k, angle, a(mix(0xFF8DB8FF, -1, flash)), devicePx());
      text("§lApplied", to + half + 7, middle - 4.5F, Math.round(255 * land) << 24 | 0xFFFFFF);
      return;
    }
    boolean ready = changed && !busy;
    button("Apply", null, b[0], b[1], b[2], b[3], "wear", ready && over(b, mx, my), ready ? 2 : 0);
  }

  private void stage(float mx, float my, boolean locked) {
    float sx = stageX(), sy = stageY(), sh = stageH();
    fill(sx, sy, STAGE, sh, 8, 0xFF0B0D12);
    shade(sx + 1, sy + sh * 0.35F, STAGE - 2, sh * 0.4F, 0x00203A6E, 0x59203A6E);
    shade(sx + 1, sy + sh * 0.75F, STAGE - 2, sh * 0.25F - 2, 0x59203A6E, 0x00203A6E);
    outline(sx, sy, STAGE, sh, 8, 0xFF2B323F);
    if (dragging) {
      if (Mouse.isButtonDown(0)) {
        // this is read in screen pixels every frame, so a slow drag turns smoothly at any GUI scale
        int pixelX = Mouse.getX(), pixelY = Mouse.getY();
        camera.drag((pixelX - dragPixelX) * px, (dragPixelY - pixelY) * px);
        dragPixelX = pixelX;
        dragPixelY = pixelY;
      } else {
        dragging = false;
        camera.release();
      }
    }
    camera.update();
    if (fade > 0.01F) {
      float step = (float) (now / 1.0e9 % 1000 * Math.PI * 1.1);
      clip(sx + 1, sy + 1, STAGE - 2, sh - 2);
      try {
        Minecraft mc = Minecraft.getMinecraft();
        float x = (sx + 1) * k, y = (sy + 1) * k, w = (STAGE - 2) * k, h = (sh - 2) * k;
        if (locked && mc.thePlayer != null)
          Gfx.player(x, y, w, h, camera.yaw, camera.pitch, camera.zoom, step, Gfx.cape(mc.thePlayer), fade);
        else {
          float turned = camera.yaw + 360 * glide(since(appliedAt, 0.95F));
          float swap = previous == null ? 1 : glide(since(swappedAt, 0.45F));
          if (swap >= 1) previous = null;
          // the new look appears from the feet up, along a line of light
          float edge = snap(sy + sh - 2 - (sh - 4) * swap);
          clip(sx, edge, STAGE, sy + sh - edge);
          look().draw(x, y, w, h, turned, step);
          unclip();
          if (previous != null) {
            clip(sx, sy, STAGE, edge - sy);
            previous.draw(x, y, w, h, turned, step);
            unclip();
            light(edge, 1);
          }
          float rise = since(appliedAt, 0.95F);
          if (rise < 1) light(sy + sh - sh * glide(rise), (float) Math.sin(Math.PI * rise));
        }
      } catch (Throwable error) {
        Sui.reportOnce("wardrobe player", error);
      } finally {
        unclip();
      }
    }
  }

  private void shelf(float mx, float my) {
    float top = shelfY(), height = shelfH();
    boolean pointer = overShelf(mx, my);
    List<dev.sui.skinchanger.SkinLibrary.Saved> skins = dev.sui.skinchanger.SkinLibrary.skins();
    List<SapphireCosmetics.Item> capes = SapphireCosmetics.capes();
    dev.sui.skinchanger.SkinLibrary.Saved skinOn = pickedSkin(), skinWorn = dev.sui.skinchanger.SkinLibrary.equipped();
    SapphireCosmetics.Item capeOn = pickedCape(), capeWorn = SapphireCosmetics.worn();
    int count = shelfCount();
    float fringe = fringe();
    clip(roomX() - fringe, top - fringe, roomW() + 2 * fringe, height + 2 * fringe);
    try {
      for (int i = 0; i < count; i++) {
        float[] a = shelfItem(i);
        float x = a[0], y = a[1], iw = a[2], ih = a[3], art = ih - 30;
        if (y + ih <= top || y >= top + height) continue;
        dev.sui.skinchanger.SkinLibrary.Saved skin = capeRoom ? null : skins.get(i);
        SapphireCosmetics.Item cape = !capeRoom || i == 0 ? null : capes.get(i - 1);
        boolean picked = capeRoom ? cape == capeOn : skin == skinOn, worn = capeRoom ? cape == capeWorn : skin == skinWorn;
        Object id = skin != null ? skin : cape != null ? cape : "no cape";
        float t = hot(id, pointer && over(a, mx, my)), on = lit(id, picked);
        fill(x, y, iw, ih, 7, mix(mix(0xFF161A21, 0xFF1D232D, t), 0xFF172849, on));
        outline(x, y, iw, ih, 7, mix(mix(0xFF262C37, 0xFF495369, t), 0xFF4F8DFF, on));
        if (skin != null) {
          if (fade > 0.01F)
            try {
              Gfx.player((x + 4) * k, (y + 3) * k, (iw - 8) * k, art * k, SapphireCosmetics.Camera.FRONT + t * 20, -8, 1.08F, Float.NaN,
                  null, dev.sui.skinchanger.OwnSkin.texture(skin.url, skin.slim), skin.slim, fade);
            } catch (Throwable error) {
              Sui.reportOnce("skin card", error);
            }
          if (skin.favorite) glyph("sparkles", x + 6, y + 6, 9, 0xFFF2C94C);
          float dots = Math.max(t, on);
          if (dots > 0.01F) {
            float[] d = skinDots(a);
            boolean over = pointer && over(d, mx, my) || skinMenu && picked;
            for (int dot = -1; dot <= 1; dot++)
              fill(d[0] + d[2] / 2 + dot * 4 - 1.25F, d[1] + d[3] / 2 - 1.25F, 2.5F, 2.5F, 1.25F, mix(0x00A8AEBB, over ? -1 : 0xFFA8AEBB, dots));
          }
        } else {
          float capeH = art - 10, capeW = capeH / 1.6F, capeX = x + (iw - capeW) / 2, capeY = y + 8;
          if (cape == null) outline(capeX, capeY, capeW, capeH, 3, 0xFF5A6476);
          else {
            // the outer face of the cape, with its pixels kept square
            Minecraft.getMinecraft().getTextureManager().bindTexture(cape.texture);
            Gfx.nearest();
            Gfx.texturedQuad(capeX * k, capeY * k, capeW * k, capeH * k, 1 / 64F, 1 / 32F, 11 / 64F, 17 / 32F, a(-1));
          }
        }
        String name = skin != null ? T.raw(skin.name) : cape != null ? T.raw(cape.label) : "No cape";
        middle(fit(name, iw - 10, 0.95F), x, iw, y + ih - 24, 0.95F, picked ? -1 : 0xFFDDE1E8);
        if (worn) middle("Wearing", x, iw, y + ih - 13, 0.85F, 0xFF8DB8FF);
      }
    } finally {
      unclip();
    }
    if (!capeRoom && count == 0) middle(fit("Your saved skins show up here.", roomW(), 1), roomX(), roomW(), top + height / 2 - 5, 1, 0xFFA8AEBB);
    if (capeRoom && count == 1)
      middle(fit("Capes your Minecraft account owns show up here.", roomW(), 1), roomX(), roomW(), top + itemH() + 14, 1, 0xFFA8AEBB);
    float maximum = maxShelfScroll();
    if (maximum > 0) {
      float thumb = Math.max(14, height * height / (height + maximum));
      fill(roomX() + roomW() + 5, top + (height - thumb) * shelfScroll[capeRoom ? 1 : 0] / maximum, 2, thumb, 1, 0x38FFFFFF);
    }
  }

  private void foot(float mx, float my) {
    dev.sui.skinchanger.SkinLibrary.Saved skin = pickedSkin();
    SapphireCosmetics.Item cape = pickedCape();
    float x = roomX(), y = footY(), room = nameRoom();
    boolean changed = skinChanged() || capeChanged(), busy = dev.sui.skinchanger.SkinLibrary.busy();
    applyButton(mx, my, changed, busy);
    if (renaming) {
      fill(x, y, room, 21, 6, 0xFF0D1015);
      outline(x, y, room, 21, 6, 0xFF4F8DFF);
      input(skinField(true), x + 7, y + 10.5F, room - 14, "Name this skin");
      return;
    }
    String status = dev.sui.skinchanger.SkinLibrary.status();
    boolean failed = !busy && !status.isEmpty() && dev.sui.skinchanger.SkinLibrary.statusError();
    String worn = (skin == null ? "" : skin.name + ", ") + (cape == null ? T.t("no cape") : T.f("%s cape", cape.label));
    left(fit(failed ? status : T.f(changed ? "Trying on %s" : "Wearing %s", worn), room, 1), x, y + 10.5F, failed ? DANGER : 0xFFA8AEBB);
  }

  /**
   * Returns the room to the left of the Apply button, including while it is wider to show "Applied".
   */
  private float nameRoom() {
    return roomW() - wardrobeButton(WEAR)[2] - applyGrowth() - 14;
  }

  /**
   * Returns how much wider the Apply button is to show "Applied" with its gem in front.
   */
  private float applyGrowth() {
    return Math.max(18, (float) Math.ceil(21 * 0.47F + 7 + width("§lApplied") + 14 - wardrobeButton(WEAR)[2]));
  }

  private boolean wardrobeClick(float mx, float my) {
    pressedAction = 0;
    if (!skinMenu && overStage(mx, my)) {
      long at = System.currentTimeMillis();
      if (at - clickedAt < 300) camera.reset();
      clickedAt = at;
      dragging = true;
      dragPixelX = Mouse.getX();
      dragPixelY = Mouse.getY();
      return true;
    }
    if (inGame()) return false;
    if (skinMenu) {
      for (int action = MODEL; action <= DELETE; action++)
        if (over(wardrobeButton(action), mx, my) && over(skinMenuBox(), mx, my)) pressedAction = action;
      if (!over(skinMenuBox(), mx, my)) skinMenu = false;
      return true;
    }
    for (int i = 0; i < 2; i++)
      if (over(roomTab(i), mx, my)) {
        if (capeRoom != (i == 1)) {
          Gfx.click();
          stopTyping();
          capeRoom = i == 1;
          camera.face(capeRoom);
        }
        return true;
      }
    if (!capeRoom) {
      boolean inAdd = over(skinAddBox(), mx, my);
      skinField(false).setFocused(inAdd);
      if (inAdd) {
        if (renaming) finishRename(false);
        return true;
      }
      if (renaming && !inside(roomX(), footY(), nameRoom(), 21, mx, my)) finishRename(false);
    }
    if (over(wardrobeButton(WEAR), mx, my)) pressedAction = WEAR;
    if (pressedAction != 0) return true;
    if (overShelf(mx, my))
      for (int i = 0, count = shelfCount(); i < count; i++)
        if (over(shelfItem(i), mx, my)) {
          Gfx.click();
          Look before = look();
          if (capeRoom) {
            capePicked = i == 0 ? null : SapphireCosmetics.capes().get(i - 1);
            capeTried = true;
          } else skinPicked = dev.sui.skinchanger.SkinLibrary.skins().get(i);
          changed(before);
          skinMenu = !capeRoom && over(skinDots(shelfItem(i)), mx, my);
          return true;
        }
    return false;
  }

  /**
   * Invoked when a button is released while hovered.
   */
  private void wardrobeAction(int action, float mx, float my) {
    if (menu.view != ModuleMenu.View.COSMETICS || inGame() || !over(wardrobeButton(action), mx, my)) return;
    dev.sui.skinchanger.SkinLibrary.Saved picked = pickedSkin();
    if (action == WEAR) {
      if (applyAt != 0 || dev.sui.skinchanger.SkinLibrary.busy() || !skinChanged() && !capeChanged()) return;
      Gfx.click();
      applyAt = UiClock.nanos();
      appliedAt = 0;
      if (capeChanged()) SapphireCosmetics.wear(pickedCape());
      if (skinChanged()) dev.sui.skinchanger.SkinLibrary.apply(picked);
      return;
    }
    skinMenu = false;
    if (picked == null || action == DELETE && picked == dev.sui.skinchanger.SkinLibrary.equipped()) return;
    Gfx.click();
    if (action == MODEL) {
      Look before = look();
      dev.sui.skinchanger.SkinLibrary.setSlim(picked, !picked.slim);
      changed(before);
    } else if (action == RENAME) {
      renaming = true;
      skinPicked = picked;
      GuiTextField name = skinField(true);
      name.setText(picked.name);
      name.setFocused(true);
      name.setCursorPositionEnd();
      skinField(false).setFocused(false);
    } else if (action == FAVORITE) dev.sui.skinchanger.SkinLibrary.favorite(picked);
    else if (action == DELETE) {
      dev.sui.skinchanger.SkinLibrary.delete(picked);
      skinPicked = null;
    }
  }

  private void finishRename(boolean save) {
    if (save && skinName != null) dev.sui.skinchanger.SkinLibrary.rename(pickedSkin(), skinName.getText());
    renaming = false;
    if (skinName != null) skinName.setFocused(false);
  }

  private void stopTyping() {
    if (skinAdd != null) skinAdd.setFocused(false);
    if (renaming) finishRename(false);
  }

  /**
   * Whether one of the text boxes in the Wardrobe is focused.
   */
  boolean typing() {
    return menu.view == ModuleMenu.View.COSMETICS && !inGame() && !capeRoom
        && (renaming || skinAdd != null && skinAdd.isFocused());
  }

  /**
   * Handle a key for the text boxes in the Wardrobe.
   *
   * <p>Enter adds or renames, and Escape leaves the box.
   */
  boolean typed(char c, int key) {
    if (!typing()) return false;
    boolean enter = key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER;
    if (renaming) {
      if (enter) finishRename(true);
      else if (key == Keyboard.KEY_ESCAPE) finishRename(false);
      else skinName.textboxKeyTyped(c, key);
      return true;
    }
    if (enter) {
      dev.sui.skinchanger.SkinLibrary.add(skinAdd.getText());
      skinAdd.setText("");
    } else if (key == Keyboard.KEY_ESCAPE) {
      skinAdd.setFocused(false);
    } else {
      skinAdd.textboxKeyTyped(c, key);
    }
    return true;
  }

  boolean click(int guiX, int guiY, int button) {
    if (hiddenExtra(menu.selected)) {
      back();
      return true;
    }
    layout(menu.width, menu.height);
    float mx = guiX / k, my = guiY / k;
    if (button != 0 || closingAt != 0) return true;
    if (profilesOpen && !over(railBox(), mx, my)) {
      profilesOpen = false;
      confirmKey = "";
      return true;
    }
    // a scrollbar can be grabbed by its thumb, or its track clicked to bring the thumb under the mouse
    for (int id = 1; id < bars.length; id++) {
      float[] bar = bars[id];
      if (bar == null || profilesOpen && id != 3 || !over(bar, mx, my)) continue;
      float scroll = id == 1 ? moduleScroll : id == 2 ? rowScroll : railScroll;
      float thumbTop = bar[1] + scroll / bar[5] * (bar[3] - bar[4]);
      barDrag = id;
      barGrab = my >= thumbTop && my <= thumbTop + bar[4] ? my - thumbTop : bar[4] / 2;
      dragBar(my);
      return true;
    }
    if (profilesOpen) return railClick(mx, my);
    float[] box = searchBox();
    boolean inBox = searchShown() && over(box, mx, my);
    if (menu.search != null) {
      if (inBox && !menu.search.getText().isEmpty() && mx >= box[0] + box[2] - 20) {
        Gfx.click();
        menu.search.setText("");
      }
      menu.search.setFocused(inBox);
    }
    if (inBox) return true;
    if (menu.view == ModuleMenu.View.CARDS && over(profileButton(), mx, my)) {
      Gfx.click();
      profilesOpen = true;
      profilesAt = UiClock.nanos();
      confirmKey = "";
      railScroll = railTarget = 0;
      return true;
    }
    if (menu.view == ModuleMenu.View.CARDS && over(editButton(), mx, my)) {
      Gfx.click();
      menu.openHudEditor();
      return true;
    }
    if (over(closeButton(), mx, my)) {
      Gfx.click();
      menu.closeSheet();
      return true;
    }
    for (int i = 0; i < navCount(); i++) {
      if (!over(nav(i), mx, my)) continue;
      Gfx.click();
      if (i == CLIPS) {
        dev.sui.feature.clips.ClipsModule.open(menu);
        return true;
      }
      manageFromMods = false;
      if (i == activeNav() && !details()) {
        if (i == 0) {
          category = 0;
          moduleScroll = moduleTarget = 0;
          gridAt = UiClock.nanos();
        }
        return true;
      }
      clearSearch();
      lastQuery = modsQuery = "";
      menu.selected = null;
      if (i == 0) menu.view = ModuleMenu.View.CARDS;
      else if (i == 2) menu.openCosmetics();
      else {
        menu.view = ModuleMenu.View.SETTINGS;
        menu.globalSettings = menu.buildGlobalSettings();
      }
      return true;
    }
    if (details()) {
      if (over(backButton(), mx, my)) {
        Gfx.click();
        back();
        return true;
      }
      if (placeable(menu.selected) && over(hudButton(), mx, my)) {
        Gfx.click();
        menu.editInHud(menu.selected.nativeModule);
        return true;
      }
      if (over(resetButton(), mx, my)) {
        Gfx.click();
        if (confirm("reset")) resetModule(menu.selected);
        return true;
      }
      return rowClick(mx, my);
    }
    if (menu.view == ModuleMenu.View.SETTINGS) {
      float chipX = contentX;
      for (int tab : settingsTabs()) {
        String label = ModuleMenu.SETTINGS_TABS[tab];
        if (inside(chipX, contentY + 10, chipWidth(label), 24, mx, my)) {
          Gfx.click();
          if (tab != menu.settingsTab) {
            dev.sui.config.PerfOptions.flush();
            menu.settingsTab = tab;
            menu.globalSettings = menu.buildGlobalSettings();
          }
          return true;
        }
        chipX += chipWidth(label) + 3;
      }
      if (over(resetButton(), mx, my)) {
        Gfx.click();
        if (confirm("reset")) resetTab();
        return true;
      }
      return rowClick(mx, my);
    }
    if (menu.view == ModuleMenu.View.PROFILES) return rowClick(mx, my);
    if (menu.view == ModuleMenu.View.COSMETICS) return wardrobeClick(mx, my);
    return modsClick(mx, my);
  }

  /**
   * Return from a module's page and restore the search of the Mods page.
   */
  void back() {
    menu.leaveModule();
    if (menu.search != null) {
      menu.search.setText(menu.view == ModuleMenu.View.CARDS ? modsQuery : "");
      menu.search.setFocused(false);
    }
    lastQuery = query();
  }

  /**
   * Handle Escape.
   *
   * <p>This returns from a module's page, and anything else is left to the menu.
   */
  boolean escape() {
    if (closingAt != 0) return true;
    if (profilesOpen) {
      profilesOpen = false;
      confirmKey = "";
      return true;
    }
    if (skinMenu) {
      skinMenu = false;
      return true;
    }
    if (manageFromMods && menu.view == ModuleMenu.View.PROFILES) {
      manageFromMods = false;
      menu.view = ModuleMenu.View.CARDS;
      if (menu.search != null) menu.search.setText(modsQuery);
      return true;
    }
    if (!details()) return false;
    if (itemsOpen) {
      itemsOpen = false;
      return true;
    }
    back();
    return true;
  }

  private void resetModule(ModuleMenu.Card card) {
    if (card.nativeModule != null) {
      if (card.nativeModule instanceof InputExtra) {
        card.nativeModule.enabled(false);
        itemsOpen = false;
      }
      card.nativeModule.resetLayout();
      card.nativeModule.resetSettings();
    } else
      for (ConfigSnapshot.Section section : card.bridgeMod.sections)
        for (ConfigSnapshot.Row row : ModuleMenu.supportedRows(section)) row.reset();
    menu.saveCurrent();
  }

  /**
   * Resets every option of the open Settings tab, including the ones a search hides.
   */
  private void resetTab() {
    if (menu.settingsTab == 0) {
      StylePresets.reset(Sui.hud().modules());
      reset(Collections.singletonList(menu.menuBackgroundChoice));
      menu.saveCurrent();
      menu.globalSettings = menu.buildGlobalSettings();
      return;
    }
    if (menu.settingsTab == 4) {
      for (Row row : controlRows()) if (row.reset != null && row.changed.get()) row.reset.run();
      return;
    }
    reset(menu.globalSettings);
    menu.saveCurrent();
  }

  /**
   * Resets the settings that differ from their defaults. The caller must save.
   */
  private void reset(List<? extends Setting<?>> settings) {
    for (Setting<?> s : new ArrayList<>(settings)) {
      if (s instanceof Setting.Action || !ModuleMenu.changed(s)) continue;
      s.reset();
      menu.afterChange(s);
    }
  }

  /**
   * Where the last click on a row was, for rows with more than one line of buttons.
   */
  private float pointerY;

  private boolean rowClick(float mx, float my) {
    pointerY = my;
    if (!inside(rowsX - 5, rowTop, rowsW + 10, rowHeight, mx, my)) return false;
    for (Placed p : placed) {
      if (!inside(rowsX, p.y, rowsW, p.row.height(), mx, my)) continue;
      Row row = p.row;
      if (row.reset != null && !Float.isNaN(row.resetX) && inside(row.resetX - 2, p.y, 13, HEIGHT, mx, my)
          && !(row instanceof Slider && ctrlDown())) {
        Gfx.click();
        row.reset.run();
      } else row.click(mx, rowsX + row.inset, p.y, rowsW - row.inset);
      return true;
    }
    return false;
  }

  private boolean modsClick(float mx, float my) {
    for (int i = 0; i < MODULE_GROUPS.length; i++) {
      if (over(filter(i), mx, my)) {
        Gfx.click();
        if (category != i) {
          category = i;
          moduleScroll = moduleTarget = 0;
          gridAt = UiClock.nanos();
        }
        return true;
      }
    }
    if (over(sortButton(), mx, my)) {
      Gfx.click();
      alphabetical = !alphabetical;
      moduleScroll = moduleTarget = 0;
      gridAt = UiClock.nanos();
      return true;
    }
    if (!inside(contentX, moduleTop, fullW, moduleHeight, mx, my)) return false;
    List<ModuleMenu.Card> list = cards();
    for (int i = 0; i < list.size(); i++) {
      float[] a = tile(i);
      if (!over(a, mx, my)) continue;
      ModuleMenu.Card card = list.get(i);
      Gfx.click();
      if (card.toggleable() && over(tileState(a), mx, my)) {
        card.toggle();
        menu.saveCurrent();
      } else openCard(card);
      return true;
    }
    return false;
  }

  /**
   * Open the page of a module from its tile.
   *
   * <p>What was typed on the Mods page is restored on return.
   */
  private void openCard(ModuleMenu.Card card) {
    modsQuery = menu.search == null ? "" : menu.search.getText();
    clearSearch();
    selfOpened = true;
    menu.openModule(card);
  }

  private void dragBar(float my) {
    float[] bar = bars[barDrag];
    if (bar == null) return;
    float range = Math.max(1, bar[3] - bar[4]);
    float to = Math.max(0, Math.min(1, (my - barGrab - bar[1]) / range)) * bar[5];
    if (barDrag == 1) moduleScroll = moduleTarget = to;
    else if (barDrag == 2) rowScroll = rowTarget = to;
    else railScroll = railTarget = to;
  }

  void drag(int guiX, int guiY) {
    if (alphaDrag) {
      layout(menu.width, menu.height);
      if (menu.paletteTarget != null) alpha(guiX / k);
      return;
    }
    // the stage follows the mouse by itself once a frame
    if (dragging) return;
    if (barDrag != 0) {
      layout(menu.width, menu.height);
      dragBar(guiY / k);
      return;
    }
    if (dragRow == null) return;
    layout(menu.width, menu.height);
    dragRow.drag(guiX / k);
  }

  void release(int guiX, int guiY) {
    if (alphaDrag) {
      alphaDrag = false;
      if (menu.paletteTarget != null) {
        dev.sui.config.GlobalOptions.pushRecentColor(menu.paletteTarget.get());
        menu.saveCurrent();
      }
    }
    dragging = false;
    camera.release();
    barDrag = 0;
    int action = pressedAction;
    pressedAction = 0;
    if (action != 0) wardrobeAction(action, guiX / k, guiY / k);
    if (dragRow instanceof Slider) ((Slider) dragRow).release();
    dragRow = null;
  }

  boolean key(int key) {
    if (menu.view == ModuleMenu.View.COSMETICS && key == Keyboard.KEY_F) {
      camera.flip();
      return true;
    }
    return false;
  }

  /**
   * Returns the tile at {@code index} of {@link #cards()} as it was last laid out, as x, y, width and height in GUI
   * units.
   */
  float[] probeTile(int index) {
    float[] t = tile(index);
    return new float[] {t[0] * k, t[1] * k, t[2] * k, t[3] * k};
  }

  /**
   * Returns the switch of the tile at {@code index} in GUI units.
   */
  float[] probeTileState(int index) {
    float[] t = tileState(tile(index));
    return new float[] {t[0] * k, t[1] * k, t[2] * k, t[3] * k};
  }

  /**
   * Returns the view of the grid in GUI units, followed by its scroll position, target and range in canvas units.
   */
  float[] probeGrid() {
    return new float[] {contentX * k, moduleTop * k, fullW * k, moduleHeight * k, moduleScroll, moduleTarget, moduleMax};
  }

  /**
   * Returns the rows drawn in the last frame, each as its label and its y in GUI units.
   */
  List<Object[]> probeRows() {
    List<Object[]> out = new ArrayList<>();
    for (Placed p : placed) out.add(new Object[] {p.row.label, p.y * k, p.row});
    return out;
  }

  /**
   * Returns the column of the rows in GUI units (x, top, width, height), followed by the scroll position and its range
   * in canvas units.
   */
  float[] probeRowArea() {
    return new float[] {rowsX * k, rowTop * k, rowsW * k, rowHeight * k, rowScroll, rowTarget, rowMax};
  }

  /**
   * Returns the opacity of the panel in the last frame and its offset below its place in canvas units.
   */
  float[] probePanel() {
    float open = settle(since(openedAt, now, OPEN)), leave = closingAt == 0 ? 0 : since(closingAt, now, CLOSE);
    return new float[] {open * (1 - leave), (cameFrom == null ? (1 - open) * 8 : 0) + leave * 4, pageAt == 0 ? 1 : settle(since(pageAt, now, PAGE))};
  }

  /**
   * Returns an eased value, or NaN if it was never drawn.
   *
   * @param map 0 for hover, 1 for switches or 2 for glides.
   * @param key What the value is remembered by.
   */
  float probeEase(int map, Object key) {
    float[] value = (map == 0 ? hovers : map == 1 ? switches : glides).get(key);
    return value == null ? Float.NaN : value[0];
  }

  /**
   * Returns the GUI units per canvas unit.
   */
  float probeUnit() {
    return k;
  }

  /**
   * Returns the box of a named control on the current page in GUI units, or null if the name is unknown.
   */
  float[] probe(String what) {
    layout(menu.width, menu.height);
    float[] a = null;
    if (what.equals("panel")) a = new float[] {panelX, panelY, panelW, panelH};
    else if (what.startsWith("nav ")) a = nav(Integer.parseInt(what.substring(4)));
    else if (what.equals("close")) a = closeButton();
    else if (what.equals("search")) a = searchBox();
    else if (what.equals("profiles")) a = profileButton();
    else if (what.equals("rail edit")) a = menu.view == ModuleMenu.View.CARDS && !profilesOpen ? editButton() : railEdit();
    else if (what.startsWith("rail ")) a = railRow(Integer.parseInt(what.substring(5)));
    else if (what.equals("back")) a = backButton();
    else if (what.equals("reset")) a = resetButton();
    else if (what.equals("edit")) a = hudButton();
    else if (what.equals("sort")) a = sortButton();
    else if (what.equals("modal save")) a = modalButton(true);
    else if (what.equals("modal cancel")) a = modalButton(false);
    else if (what.equals("value box")) a = valueBoxAt().clone();
    else if (what.equals("palette")) a = paletteBox();
    else if (what.equals("palette opacity")) a = alphaTrack();
    else if (what.equals("palette type")) a = hexBox();
    else if (what.startsWith("palette cell ")) a = paletteCell(Integer.parseInt(what.substring(13)), false);
    else if (what.startsWith("group ")) a = filter(Integer.parseInt(what.substring(6)));
    else if (what.startsWith("tab ")) {
      float x = contentX;
      int wanted = Integer.parseInt(what.substring(4));
      for (int tab : settingsTabs()) {
        float cw = chipWidth(ModuleMenu.SETTINGS_TABS[tab]);
        if (tab == wanted) a = new float[] {x, contentY + 10, cw, 24};
        x += cw + 3;
      }
    }
    return a == null ? null : new float[] {a[0] * k, a[1] * k, a[2] * k, a[3] * k};
  }
}
