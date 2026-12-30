package dev.replay.ui;

import dev.sapphire.text.T;
import dev.replay.api.CameraKey;
import dev.replay.api.Clip;
import dev.replay.api.Edits;
import dev.replay.api.LibraryItem;
import dev.replay.api.Project;
import dev.replay.api.SourceDetails;
import dev.replay.api.Span;
import dev.replay.api.Title;
import dev.replay.ui.kit.Look;
import dev.replay.ui.kit.Menu;
import dev.replay.ui.kit.Ui;
import dev.replay.ui.kit.Zone;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Shows the ruler, titles, camera keys and clips over time, and handles what the mouse does to them.
 */
final class Timeline {
  private enum Kind { SCRUB, MOVE, TRIM_START, TRIM_END, TITLE, TITLE_START, TITLE_END, KEY, MARQUEE, RANGE_START, RANGE_END }

  private static final class Drag {
    Kind kind;
    int id, tick;
    double grab;
    Project start;
    Set<Integer> before = Collections.emptySet();
    boolean playing;
    int slot;

    /**
     * The ticks by which everything from a clip on stays to the right while its start is trimmed.
     */
    int shift, shiftFrom;
  }

  private static final int[] STEPS = {1, 2, 5, 10, 15, 30, 60, 120, 300, 600, 1800};
  private static final float PAD = 12, RULER = 17, TITLES = 19, KEYS = 15, HEAD = 16, EDGE = 6, SNAP = 6;

  private final EditorScreen screen;
  private final Desk desk;
  private Ui ui;
  private float x, y, w, h, titleTop, titleHeight, keyTop, keyHeight, clipTop, clipHeight;

  /**
   * The size of a tick in units, the tick at the left edge, and the size the zoom moves to.
   */
  private double scale, left, goal;
  private float zoom = 1;
  private double anchorTick;
  private float anchorX;
  private boolean anchored, following = true;
  private float grow = 1;
  boolean blade;
  private Drag drag;

  /**
   * Whether Escape ended the drag, in which case the rest of it does nothing.
   */
  private boolean cancelled;
  private double guide = -1;
  private float panFrom = -1;
  private double panLeft;

  /**
   * Where something from the shelf would be inserted, or -1.
   */
  private int dropSlot = -1;
  private int dropTicks;

  Timeline(EditorScreen screen, Desk desk) {
    this.screen = screen;
    this.desk = desk;
  }

  private float at(double tick) {
    double out = x + PAD + (tick - left) * scale;
    if (grow >= 1) return (float) out;
    double pivot = x + PAD + (desk.time() - left) * scale;
    return (float) (pivot + (out - pivot) * grow);
  }

  double tick(float px) {
    return left + (px - x - PAD) / scale;
  }

  private int length() {
    return Math.max(20, desk.now().duration());
  }

  private double visible() {
    return (w - 2 * PAD) / scale;
  }

  private void view() {
    double fit = (w - 2 * PAD) / length(), want = Math.min(fit * zoom, 40);
    boolean frozen = drag != null && drag.kind != Kind.SCRUB && drag.kind != Kind.MARQUEE || dropSlot >= 0;
    if (scale <= 0) scale = want;
    if (!frozen && scale != want) {
      float from = (float) Math.log(scale / want), to = ui.approach(from, 0, Look.GLIDE);
      scale = to == 0 ? want : want * Math.exp(to);
      if (anchored) left = goal = anchorTick - (anchorX - x - PAD) / scale;
      if (to == 0) anchored = false;
    }
    if (panFrom >= 0) {
      left = goal = panLeft - (ui.mx - panFrom) / scale;
      following = false;
    }
    double most = Math.max(0, length() - visible());
    if (!frozen) goal = Math.max(0, Math.min(most, goal));
    if (desk.playing() && following && drag == null) {
      double time = desk.time();
      if (time > goal + visible() * 0.8 || time < goal) goal = Math.max(0, Math.min(most, time - visible() * (time < goal ? 0.2 : 0.8)));
    }
    if (!anchored) {
      float gap = (float) ((goal - left) * scale), rest = ui.approach(0, gap, 0.12F);
      left = Math.abs(gap) < 0.01F ? goal : left + rest / scale;
    }
  }

  void zoom(float factor, float px) {
    // a match of several hours has to zoom in as far as a short clip for exact cuts
    float most = Math.max(64, (float) (8 * length() / (w - 2 * PAD)));
    float next = Math.max(1, Math.min(most, zoom * factor));
    if (next == zoom) return;
    zoom = next;
    anchorX = px < 0 ? Math.max(x + PAD, Math.min(x + w - PAD, at(desk.time()))) : px;
    anchorTick = tick(anchorX);
    anchored = true;
    ui.moving(0.3F);
  }

  void fit() {
    zoom = 1;
    anchored = false;
    goal = 0;
    ui.moving(0.3F);
  }

  boolean zoomed() {
    return zoom > 1;
  }

  /**
   * Bring the playhead into view after a jump.
   */
  void follow() {
    following = true;
    double time = desk.time();
    if (scale > 0 && (time < left || time > left + visible())) goal = Math.max(0, time - visible() / 2);
  }

  /**
   * Forget what was remembered of another project.
   */
  void reset() {
    scale = 0;
    left = goal = 0;
    zoom = 1;
    drag = null;
  }

  boolean scrubbing() {
    return drag != null && drag.kind == Kind.SCRUB;
  }

  /**
   * Undo the current drag.
   *
   * @return Whether there was one.
   */
  boolean cancelDrag() {
    if (drag == null || drag.kind == Kind.SCRUB) return false;
    desk.revert();
    drag = null;
    cancelled = true;
    return true;
  }

  void pan(boolean on) {
    if (on && ui != null && ui.pointer(x, y, w, h)) {
      panFrom = ui.mx;
      panLeft = left;
      anchored = false;
    } else if (!on) panFrom = -1;
  }

  void draw(Ui ui, float x, float y, float w, float h, float grow) {
    this.ui = ui;
    this.x = x;
    this.y = y;
    this.w = w;
    this.h = h;
    this.grow = grow;
    Project p = desk.now();
    boolean keys = desk.flying();
    packsDiffer = PackNames.differ(p);
    for (Clip clip : p.clips) keys |= !clip.keys.isEmpty();
    titleHeight = ui.ease("lanes", 4, p.titles.isEmpty() ? 0 : TITLES, Look.GLIDE);
    keyHeight = ui.ease("lanes", 5, keys ? KEYS : 0, Look.GLIDE);
    titleTop = y + RULER;
    keyTop = titleTop + titleHeight;
    clipTop = keyTop + keyHeight + 3;
    clipHeight = Math.max(24, y + h - 7 - clipTop);
    view();
    if (!ui.holding()) {
      cancelled = false;
      if (drag != null) end();
    }
    if (drag != null) {
      scrollAtEdge();
      update(ui.mx);
    }
    guide = drag == null ? -1 : guide;

    ui.zone("timeline", x, y, w, h).wheel(this::wheel).right(() -> menuEmpty(ui.mx));
    ui.clip(x, y, w, h);
    ruler(p);
    if (titleHeight > 1) titles(p);
    clips(p);
    if (keyHeight > 1) keys(p);
    range(p);
    guideLine();
    playhead(p);
    ui.unclip();
    if (drag != null && drag.kind == Kind.MARQUEE) marquee();
    if (blade && ui.pointer(x, clipTop, w, clipHeight)) {
      ui.rect(ui.snap(ui.mx), clipTop - 2, 1, clipHeight + 4, 0xB0FFFFFF);
      ui.icon("scissors", ui.mx + 4, clipTop + 2, 10, -1);
    }
  }

  private void wheel(float notches) {
    if (ui.ctrl || ui.alt) zoom(notches > 0 ? 1.25F : 0.8F, ui.mx);
    else {
      anchored = false;
      following = false;
      goal -= notches * 60 / scale;
    }
  }

  private void scrollAtEdge() {
    if (zoom <= 1 && drag.kind != Kind.TITLE_END) return;
    float over = ui.mx < x + 24 ? ui.mx - x - 24 : ui.mx > x + w - 24 ? ui.mx - x - w + 24 : 0;
    if (over == 0) return;
    double by = Math.max(-24, Math.min(24, over)) * ui.dt * 14 / scale;
    left = goal = Math.max(0, Math.min(Math.max(0, length() - visible()), left + by));
    ui.moving(0.1F);
  }

  private void ruler(Project p) {
    ui.zone("ruler", x, y, w, RULER + titleHeight).press(() -> begin(Kind.SCRUB, 0, 0)).click(this::endClick).drag(this::dragged)
        .wheel(this::wheel).right(() -> menuEmpty(ui.mx));
    int step = STEPS[STEPS.length - 1];
    for (int i = STEPS.length - 1; i >= 0; i--) if (STEPS[i] * 20 * scale >= 58) step = STEPS[i];
    double minor = Math.max(1, step / 5.0) * 20;
    if (step == 1 && scale >= 4) minor = 1;
    int from = (int) Math.max(0, Math.floor(left / minor) - 1), to = (int) Math.ceil((left + (w / scale)) / minor);
    ui.beginShapes();
    for (int i = from; i <= to; i++) {
      double tick = i * minor;
      boolean major = Math.abs(tick / (step * 20) - Math.rint(tick / (step * 20))) < 1e-6;
      float px = ui.snap(at(tick));
      ui.bar(px, y + RULER - (major ? 6 : 3), ui.px, major ? 6 : 3, major ? 0xFF4A5262 : 0xFF343A46);
    }
    ui.endShapes();
    for (int i = (int) Math.max(0, Math.floor(left / (step * 20)) - 1); i * step * 20 <= left + w / scale; i++) {
      String text = Words.length(i * step * 20);
      float px = at(i * step * 20) + 3;
      if (px + ui.width(text, 8.5F) < x + w - 2) ui.text(text, px, y + 6, 8.5F, 0xFF7C8596);
    }
    ui.rect(x, y + RULER - ui.px, w, ui.px, 0xFF262B33);
  }

  /**
   * Returns where a clip is shown.
   *
   * <p>It glides to its place, and stays under the pointer while it is moved.
   */
  private float shown(Object id, double tick, boolean now) {
    if (now) {
      ui.set(id, 4, (float) tick);
      return (float) tick;
    }
    // ticks are large and units small, so the glide ends below half a pixel
    float is = ui.ease(id, 4, (float) tick, Look.GLIDE);
    return Math.abs(is - tick) * scale < 0.3 ? (float) tick : is;
  }

  private void clips(Project p) {
    ui.zone("clip lane", x, clipTop - 2, w, y + h - clipTop + 2).press(() -> {
      if (!ui.shift) desk.nothing();
    }).drag((dx, dy, done) -> marqueeTo(dx, done)).wheel(this::wheel).right(() -> menuEmpty(ui.mx));
    ui.fill(x + 4, clipTop - 2, w - 8, clipHeight + 4, 7, 0x59090C10);
    if (p.clips.isEmpty() && dropSlot < 0) {
      ui.centered("Drag a clip here from the library", x + w / 2, clipTop + clipHeight / 2, 10, Look.DIM);
      return;
    }
    List<Integer> moving = drag != null && drag.kind == Kind.MOVE ? new ArrayList<>(desk.clips) : Collections.<Integer>emptyList();
    int gap = 0;
    for (int id : moving) gap += p.clip(id) == null ? 0 : p.clip(id).duration();
    int slot = drag != null && drag.kind == Kind.MOVE ? drag.slot : dropSlot, stays = 0, offset = 0, carried = 0;
    if (dropSlot >= 0) gap = dropTicks;
    float bar = -1;
    for (int i = 0; i < p.clips.size(); i++) {
      Clip clip = p.clips.get(i);
      Object id = Ui.key("clip", clip.id);
      if (moving.contains(clip.id)) continue;
      if (slot >= 0) {
        if (stays == slot) {
          bar = offset + gap / 2F;
          offset += gap;
        }
        float start = shown(id, offset, false);
        offset += clip.duration();
        stays++;
        clip(p, i, clip, start, start + clip.duration(), 1, false);
      } else {
        int push = drag != null && drag.shift != 0 && i > drag.shiftFrom ? drag.shift : 0;
        int trimmed = drag != null && drag.shift != 0 && i == drag.shiftFrom ? drag.shift : 0;
        float start = shown(id, p.clipStart(i) + push + trimmed, drag != null && drag.kind == Kind.TRIM_START && i == drag.shiftFrom);
        clip(p, i, clip, start, start + clip.duration(), 1, true);
      }
    }
    if (slot >= 0 && stays == slot) bar = offset + gap / 2F;
    if (bar >= 0) {
      float wide = Math.max(3, (float) (gap * scale) - 2), mid = at(bar);
      ui.fill(mid - wide / 2, clipTop, wide, clipHeight, 6, 0x264F8DFF);
      ui.outline(mid - wide / 2, clipTop, wide, clipHeight, 6, 0x804F8DFF);
    }
    for (int i = 0; i < p.clips.size(); i++) {
      Clip clip = p.clips.get(i);
      if (!moving.contains(clip.id)) continue;
      float start = (float) (tick(ui.mx) - drag.grab + carried);
      carried += clip.duration();
      shown(Ui.key("clip", clip.id), start, true);
      clip(p, i, clip, start, start + clip.duration(), 0.72F, false);
    }
    if (slot < 0 && drag == null) for (int i = 0; i + 1 < p.clips.size(); i++) if (p.overlapAfter(i) > 0) blend(p, i);
  }

  /**
   * Whether clips have different resource packs, which makes it worth showing them.
   */
  private boolean packsDiffer;

  private void clip(Project p, int index, Clip clip, float start, float end, float opacity, boolean reacts) {
    float x1 = ui.snap(at(start)) + 0.5F, x2 = ui.snap(at(end)) - 0.5F;
    if (x2 < x || x1 > x + w) {
      if (reacts || drag != null) ui.hot(clip);
      return;
    }
    float cw = Math.max(2, x2 - x1), keep = ui.fade;
    ui.fade *= opacity;
    LibraryItem item = Sources.item(clip.source);
    boolean missing = item == null || !item.playable(), selected = desk.clips.contains(clip.id);
    Object body = Ui.key(clip.id, "body"), head = Ui.key(clip.id, "head");
    float t = Math.max(ui.hot(head), ui.hot(body) * 0.4F), on = ui.lit(head, selected), bodyTop = clipTop + HEAD, bodyHeight = clipHeight - HEAD - 2;
    ui.fill(x1, clipTop, cw, clipHeight, 5, missing ? 0xFF2B2126 : Look.mix(Look.mix(0xFF232B3A, 0xFF2D3850, t), 0xFF2B4A80, on));
    if (missing) {
      if (cw > 40) ui.icon("triangle-alert", x1 + 7, clipTop + 4, 9, Look.WARN);
      ui.text(ui.trim("File missing", cw - 26), x1 + 20, clipTop + HEAD / 2, 9, Look.WARN);
    } else if (cw > 24) {
      boolean pack = clip.packs != null && packsDiffer;
      float inset = pack ? 14 : 0;
      if (pack) PackNames.icon(ui, clip.packs.isEmpty() ? null : clip.packs.get(0), x1 + 5, clipTop + HEAD / 2 - 5, 10);
      String name = Sources.shown(item), tail = Words.length(clip.end - clip.start) + (clip.speed.num == clip.speed.den ? "" : "  " + speed(clip));
      float tw = ui.width(tail, 9);
      boolean both = cw > tw + 50 + inset;
      if (both) ui.right(tail, x2 - 7, clipTop + HEAD / 2, 9, 0xFFA3AEC2);
      if (!pack || cw >= 60) ui.text(ui.trim(name, cw - 12 - inset - (both ? tw + 8 : 0), 9.5F), x1 + 6 + inset, clipTop + HEAD / 2, 9.5F, 0xFFEAF0FB);
    }
    ui.clip(x1 + 1.5F, bodyTop, cw - 3, bodyHeight);
    float from = Math.max(x1, x), to = Math.min(x2, x + w);
    if (!missing && bodyHeight > 8) {
      float tile = bodyHeight * 16 / 9;
      for (int i = (int) Math.floor((from - x1) / tile); x1 + i * tile < to; i++) {
        float middle = Math.min(cw, (i + 0.5F) * tile) / cw;
        // nearby pictures are the same file. whole seconds let the cache work while the zoom moves
        int tick = clip.start + Math.round(middle * (clip.end - clip.start)) / 20 * 20;
        Sources.picture(ui, clip.source, Math.max(clip.start, tick), x1 + i * tile, bodyTop, tile, bodyHeight, 0, 0xE6FFFFFF);
      }
      details(clip, x1, cw, bodyTop, bodyHeight, from, to);
    }
    fade(clip, x1, x2, bodyTop, bodyHeight);
    ui.unclip();
    if (on > 0.01F) ui.outline(x1, clipTop, cw, clipHeight, 5, Look.alpha(Look.ACCENT_SOFT, on));
    ui.fade = keep;
    if (reacts) clipZones(clip, index, missing, x1, x2, cw, body, head, bodyTop, bodyHeight);
    if (!missing && opacity == 1) marks(p, index, clip, x1, cw, bodyTop, reacts);
  }

  private static String speed(Clip clip) {
    return T.number(Words.number((double) clip.speed.num / clip.speed.den, 2)) + "x";
  }

  /**
   * Draw the activity along the bottom and the parts with an open menu.
   */
  private void details(Clip clip, float x1, float cw, float top, float height, float from, float to) {
    SourceDetails details = Sources.details(clip.source);
    if (details == null) return;
    double unit = cw / (double) (clip.end - clip.start);
    ui.beginShapes();
    for (Span open : details.screens) {
      float a = (float) (x1 + (open.start - clip.start) * unit), b = (float) (x1 + (open.end - clip.start) * unit);
      if (b > from && a < to) ui.bar(a, top, b - a, height, 0x38628FD8);
    }
    float[] activity = details.activity;
    if (activity != null && activity.length > 0) {
      float tall = height * 0.35F;
      ui.quad(from, top + height - tall * 1.3F, 0, from, top + height, 0xB0080A0E, to, top + height, 0xB0080A0E, to, top + height - tall * 1.3F, 0);
      for (float px = x1 + (float) Math.floor((from - x1) / 3) * 3; px < to; px += 3) {
        int i = (int) ((clip.start + (px - x1) / unit - details.item.startTick) / 10);
        if (i < 0 || i >= activity.length) continue;
        float size = (float) Math.sqrt(activity[i]) * tall;
        ui.bar(px, top + height - size, 2, size, 0x90B9CBEA);
      }
    }
    ui.endShapes();
  }

  private void fade(Clip clip, float x1, float x2, float top, float height) {
    if (clip.fadeIn == 0 && clip.fadeOut == 0) return;
    float in = Math.min(x2 - x1, (float) (clip.fadeIn * scale)), out = Math.min(x2 - x1, (float) (clip.fadeOut * scale)), bottom = top + height;
    ui.beginShapes();
    if (in > 0) ui.quad(x1, top, 0x99000000, x1, bottom, 0x99000000, x1 + in, top, 0x99000000, x1 + in, top, 0x99000000);
    if (out > 0) ui.quad(x2, top, 0x99000000, x2 - out, top, 0x99000000, x2, bottom, 0x99000000, x2, bottom, 0x99000000);
    if (in > 0) ui.line(x1, bottom, x1 + in, top, 1, 0xB0FFFFFF);
    if (out > 0) ui.line(x2 - out, top, x2, bottom, 1, 0xB0FFFFFF);
    ui.endShapes();
  }

  private void marks(Project p, int index, Clip clip, float x1, float cw, float top, boolean reacts) {
    SourceDetails details = Sources.details(clip.source);
    if (details == null) return;
    for (int i = 0; i < details.highlights.size(); i++) {
      dev.replay.api.Highlight mark = details.highlights.get(i);
      if (mark.tick < clip.start || mark.tick >= clip.end) continue;
      float px = x1 + cw * (mark.tick - clip.start) / (clip.end - clip.start);
      if (px < x - 6 || px > x + w + 6) continue;
      int color = Words.color(mark.kind);
      Object id = Ui.key(Ui.key(clip.id, "mark"), i);
      float t = ui.hot(id);
      ui.rect(ui.snap(px) - 0.5F, top, 1, clipHeight - HEAD - 2, Look.alpha(color, 0.4F + 0.4F * t));
      ui.gem(px, top, 4 + t, 0, color);
      if (!reacts || blade) continue;
      double tick = p.timelineTick(index, mark.tick);
      ui.zone(id, px - 5, top - 5, 10, 10).tip(Words.highlight(mark) + ", " + Words.time(tick)).click(() -> {
        desk.seek(tick);
        follow();
      });
    }
  }

  private void clipZones(Clip clip, int index, boolean missing, float x1, float x2, float cw, Object body, Object head, float top, float height) {
    Runnable press = () -> {
      if (blade || ui.shift || ui.ctrl || desk.clips.contains(clip.id)) return;
      desk.selectClip(clip.id);
    };
    Runnable click = () -> {
      if (blade) {
        desk.split((int) Math.round(snapped(tick(ui.mx), -1, false)));
        return;
      }
      if (ui.shift || ui.ctrl) {
        desk.keyClip = 0;
        Desk.toggle(desk.clips, clip.id);
        if (!desk.clips.isEmpty()) screen.selected();
        return;
      }
      desk.selectClip(clip.id);
      desk.seek(tick(ui.mx));
    };
    Runnable menu = () -> menuClip(clip, ui.mx);
    ui.zone(body, x1, top, cw, height + 2).press(press).click(click).right(menu).wheel(this::wheel).drag((dx, dy, done) -> {
      if (ui.shift && drag == null || drag != null && drag.kind == Kind.MARQUEE) marqueeTo(dx, done);
      else if (!blade) {
        if (drag == null) begin(Kind.SCRUB, 0, 0);
        dragged(dx, dy, done);
      }
    });
    Zone grip = ui.zone(head, x1, clipTop, cw, HEAD).press(press).click(click).right(menu).wheel(this::wheel).doubleClick(screen::showInspector);
    if (cw > 24 && drag == null) grip.tip(missing ? "The file of this clip is gone" : T.f("%s. Drag to move it", Sources.title(Sources.item(clip.source))));
    if (!blade) grip.drag((dx, dy, done) -> {
      if (drag == null) {
        if (!desk.clips.contains(clip.id)) desk.selectClip(clip.id);
        begin(Kind.MOVE, clip.id, 0);
      }
      dragged(dx, dy, done);
    });
    float find = ui.buttonWidth("Find file", null, 74);
    if (missing && cw > find) {
      float bw = Math.min(cw - 12, find);
      ui.button(Ui.key(clip.id, "find"), "Find file", null, x1 + (cw - bw) / 2, top + height / 2 - 10, bw, 20, Ui.RAISED, true,
          () -> screen.relink(clip.source, ui.mx, ui.my));
    }
    if (blade) return;
    float edge = Math.min(EDGE, cw / 3);
    edge(Ui.key(clip.id, "start"), x1, edge, true, Kind.TRIM_START, clip);
    edge(Ui.key(clip.id, "end"), x2 - edge, edge, false, Kind.TRIM_END, clip);
  }

  private void edge(Object id, float left, float wide, boolean start, Kind kind, Clip clip) {
    float t = Math.max(ui.hot(id), drag != null && drag.kind == kind && drag.id == clip.id ? 1 : 0);
    if (t > 0.01F) {
      float px = start ? left + 1 : left + wide - 4;
      ui.fill(px, clipTop + 1, 3, clipHeight - 2, 1.5F, Look.alpha(-1, t));
    }
    ui.zone(id, left, clipTop, wide, clipHeight).tip("Drag to trim").wheel(this::wheel).press(() -> {
      if (!desk.clips.contains(clip.id)) desk.selectClip(clip.id);
    }).right(() -> menuClip(clip, ui.mx)).drag((dx, dy, done) -> {
      if (drag == null) begin(kind, clip.id, 0);
      dragged(dx, dy, done);
    });
  }

  private void blend(Project p, int i) {
    float a = at(p.clipStart(i + 1)), b = at(p.clipStart(i) + p.clips.get(i).duration()), top = clipTop + HEAD, bottom = clipTop + clipHeight - 2;
    ui.beginShapes();
    ui.bar(a, top, b - a, bottom - top, 0x594F8DFF);
    ui.line(a, top, b, bottom, 1, 0xC0D6E5FF);
    ui.line(a, bottom, b, top, 1, 0xC0D6E5FF);
    ui.endShapes();
    if (drag == null) ui.zone(Ui.key("blend", p.clips.get(i).id), a, top, b - a, bottom - top)
        .tip(T.f("Blend, %s. The preview cuts here, the video blends", Words.seconds(p.overlapAfter(i)))).wheel(this::wheel).click(() -> desk.selectClip(p.clips.get(i).id));
  }

  private void titles(Project p) {
    float top = titleTop + 2, height = titleHeight - 4;
    if (height < 3) return;
    for (Title title : p.titles) {
      Object id = Ui.key("title", title.id);
      int push = drag != null && drag.shift != 0 && title.start >= p.clipStart(drag.shiftFrom) ? drag.shift : 0;
      boolean dragged = drag != null && drag.id == title.id && drag.kind.name().startsWith("TITLE");
      float start = shown(id, title.start + push, dragged), x1 = at(start), x2 = Math.max(x1 + 3, at(start + title.end - title.start));
      if (x2 < x || x1 > x + w) continue;
      float t = ui.hot(id), on = ui.lit(id, desk.titles.contains(title.id)), wide = x2 - x1;
      ui.fill(x1 + 0.5F, top, wide - 1, height, 4, Look.mix(Look.mix(0xFF303B55, 0xFF3D4B6D, t), 0xFF31588F, on));
      if (on > 0.01F) ui.outline(x1 + 0.5F, top, wide - 1, height, 4, Look.alpha(Look.ACCENT_SOFT, on));
      if (wide > 22) ui.text(ui.trim(T.raw(title.text.replace('\n', ' ')), wide - 11, 9), x1 + 6, top + height / 2, 9, 0xFFE3EBFA);
      ui.zone(id, x1, top, wide, height).wheel(this::wheel).press(() -> {
        if (!ui.shift && !desk.titles.contains(title.id)) desk.selectTitle(title.id);
      }).click(() -> {
        if (ui.shift) Desk.toggle(desk.titles, title.id);
        else {
          desk.selectTitle(title.id);
          desk.seek(tick(ui.mx));
        }
      }).doubleClick(() -> {
        desk.selectTitle(title.id);
        screen.editTitle();
      }).right(() -> menuTitle(title)).drag((dx, dy, done) -> {
        if (drag == null) begin(Kind.TITLE, title.id, 0);
        dragged(dx, dy, done);
      });
      float edge = Math.min(EDGE, wide / 3);
      for (int side = 0; side < 2; side++) {
        Object end = Ui.key(id, side);
        Kind kind = side == 0 ? Kind.TITLE_START : Kind.TITLE_END;
        float px = side == 0 ? x1 : x2 - edge, hot = ui.hot(end);
        if (hot > 0.01F) ui.fill(side == 0 ? x1 + 1.5F : x2 - 4, top + 2, 2.5F, height - 4, 1, Look.alpha(-1, hot));
        ui.zone(end, px, top, edge, height).wheel(this::wheel).press(() -> desk.selectTitle(title.id)).drag((dx, dy, done) -> {
          if (drag == null) begin(kind, title.id, 0);
          dragged(dx, dy, done);
        });
      }
    }
  }

  private void keys(Project p) {
    float cy = keyTop + keyHeight / 2;
    ui.zone("key lane", x, keyTop, w, keyHeight).press(() -> {
      desk.keyClip = 0;
      begin(Kind.SCRUB, 0, 0);
    }).click(this::endClick).drag(this::dragged).wheel(this::wheel).right(() -> menuEmpty(ui.mx));
    if (drag != null && (drag.kind == Kind.MOVE || drag.shift != 0) || dropSlot >= 0) return;
    ui.beginShapes();
    for (int i = 0; i < p.clips.size(); i++) {
      CameraKey last = null;
      for (CameraKey key : p.clips.get(i).keys) {
        if (key.tick < p.clips.get(i).start || key.tick >= p.clips.get(i).end) continue;
        if (last != null && !last.playerView) ui.bar(at(p.timelineTick(i, last.tick)), cy - 0.75F, at(p.timelineTick(i, key.tick)) - at(p.timelineTick(i, last.tick)), 1.5F, 0x734F8DFF);
        last = key;
      }
    }
    ui.endShapes();
    for (int i = 0; i < p.clips.size(); i++) {
      Clip clip = p.clips.get(i);
      for (CameraKey key : clip.keys) {
        if (key.tick < clip.start || key.tick >= clip.end) continue;
        float px = at(p.timelineTick(i, key.tick));
        if (px < x - 8 || px > x + w + 8) continue;
        Object id = Ui.key(Ui.key(clip.id, "key"), key.tick);
        boolean on = desk.keyClip == clip.id && desk.keyTick == key.tick;
        float t = ui.hot(id), lit = ui.lit(id, on), pop = 1;
        if (desk.newKeyClip == clip.id && desk.newKeyTick == key.tick) pop = Look.spring(ui.since(desk.newKeyAt, 0.32F));
        float r = (5 + t * 0.8F + lit) * pop;
        ui.gem(px, cy, r + 1.3F, 0, Look.mix(Look.INK, -1, lit));
        ui.gem(px, cy, r, 0, Look.mix(Look.ACCENT, Look.ACCENT_SOFT, Math.max(t, lit)));
        if (key.playerView) ui.gem(px, cy, r * 0.55F, 0, Look.INK);
        double tick = p.timelineTick(i, key.tick);
        ui.zone(id, px - 6, keyTop, 12, keyHeight).wheel(this::wheel).press(() -> desk.selectKey(clip.id, key.tick)).click(() -> desk.seek(tick))
            .tip(drag != null ? "" : T.f(key.playerView ? "Player's view from %s" : "Camera key at %s", Words.time(tick))).right(() -> menuKey(clip, key, tick))
            .drag((dx, dy, done) -> {
              if (drag == null) begin(Kind.KEY, clip.id, key.tick);
              dragged(dx, dy, done);
            });
      }
    }
  }

  private void range(Project p) {
    if (p.range == null) return;
    float a = at(p.range.start), b = at(p.range.end), end = at(p.duration());
    ui.rect(x, y + RULER, Math.max(0, a - x), h - RULER, 0x73060709);
    ui.rect(b, y + RULER, Math.max(0, Math.max(end, x + w) - b), h - RULER, 0x73060709);
    ui.fill(a, y + RULER - 4, b - a, 3, 1.5F, Look.ACCENT);
    for (int side = 0; side < 2; side++) {
      Kind kind = side == 0 ? Kind.RANGE_START : Kind.RANGE_END;
      float px = side == 0 ? a : b, t = Math.max(ui.hot(kind), drag != null && drag.kind == kind ? 1 : 0);
      ui.fill(px - 1.5F - t / 2, y + RULER - 8, 3 + t, 9, 1.5F, Look.mix(Look.ACCENT, -1, t));
      ui.zone(kind, px - 5, y + RULER - 9, 10, 11).tip(side == 0 ? "The video starts here" : "The video ends here", side == 0 ? "Shift+I" : "Shift+O").drag((dx, dy, done) -> {
        if (drag == null) begin(kind, 0, 0);
        dragged(dx, dy, done);
      });
    }
  }

  private void guideLine() {
    float t = ui.ease("guide", 4, guide >= 0 ? 1 : 0, 0.1F, 0);
    if (guide >= 0) ui.set("guide", 5, (float) guide);
    if (t > 0.01F) ui.rect(ui.snap(at(ui.ease("guide", 5, (float) guide, 0.001F))), y + RULER, 1, h - RULER - 4, Look.alpha(Look.ACCENT_SOFT, t));
  }

  private void playhead(Project p) {
    double time = desk.time();
    int index = p.clipIndexAt(desk.tick());
    if (drag != null && drag.shift != 0 && index >= drag.shiftFrom) time += drag.shift;
    float px = ui.snap(at(time));
    if (px < x - 6 || px > x + w + 6 || p.clips.isEmpty()) return;
    ui.rect(px - 0.75F, y + RULER - 3, 1.5F, h - RULER, Look.ACCENT);
    ui.gem(px, y + RULER - 5, 6.4F, 0, Look.INK);
    ui.gem(px, y + RULER - 5, 5.2F, 0, drag != null && drag.kind == Kind.SCRUB ? Look.ACCENT_SOFT : Look.ACCENT);
  }

  private void begin(Kind kind, int id, int tick) {
    if (cancelled) return;
    drag = new Drag();
    drag.kind = kind;
    drag.id = id;
    drag.tick = tick;
    drag.start = desk.now();
    drag.slot = -1;
    drag.playing = desk.playing();
    Project p = drag.start;
    double pressed = tick(ui.pressX());
    if (kind == Kind.SCRUB) {
      if (desk.session != null) desk.session.pause();
      following = false;
      update(ui.mx);
    } else if (kind == Kind.MOVE) {
      int before = 0;
      for (Clip clip : p.clips) {
        if (clip.id == id) break;
        if (desk.clips.contains(clip.id)) before += clip.duration();
      }
      drag.grab = pressed - p.clipStart(p.clips.indexOf(p.clip(id))) + before;
    } else if (kind == Kind.TITLE) drag.grab = pressed - p.title(id).start;
    else if (kind == Kind.MARQUEE) {
      drag.grab = pressed;
      if (ui.shift) drag.before = new LinkedHashSet<>(desk.clips);
    }
  }

  private void dragged(float px, float py, boolean done) {
    if (drag == null) {
      if (done || !ui.holding("ruler") && !ui.holding("key lane")) return;
      begin(Kind.SCRUB, 0, 0);
    }
    update(px);
    if (done) end();
  }

  private void endClick() {
    if (drag != null) end();
  }

  private void marqueeTo(float px, boolean done) {
    if (drag == null) {
      if (done) return;
      begin(Kind.MARQUEE, 0, 0);
    }
    update(px);
    if (done) end();
  }

  /**
   * Limit a tick to the range and snap it to what is near, such as the playhead, cuts, highlights, keys and titles.
   */
  private double snapped(double tick, int without, boolean playhead) {
    guide = -1;
    if (ui.shift || !Prefs.data.snap) return tick;
    Project p = drag == null ? desk.now() : drag.start;
    double best = tick, gap = SNAP / scale;
    List<Double> all = new ArrayList<>();
    if (playhead) all.add(desk.time());
    for (int i = 0; i < p.clips.size(); i++) {
      Clip clip = p.clips.get(i);
      if (clip.id != without) all.add((double) p.clipStart(i));
      for (CameraKey key : clip.keys)
        if (key.tick >= clip.start && key.tick < clip.end && !(drag != null && drag.kind == Kind.KEY && drag.id == clip.id && drag.tick == key.tick))
          all.add(p.timelineTick(i, key.tick));
    }
    all.add((double) p.duration());
    if (p == desk.now() || drag != null && drag.start == desk.settled()) for (Desk.Mark mark : desk.marks()) all.add(mark.tick);
    for (Title title : p.titles) {
      if (drag != null && drag.kind.name().startsWith("TITLE") && title.id == drag.id) continue;
      all.add((double) title.start);
      all.add((double) title.end);
    }
    if (p.range != null && drag != null && drag.kind != Kind.RANGE_START && drag.kind != Kind.RANGE_END) {
      all.add((double) p.range.start);
      all.add((double) p.range.end);
    }
    for (double one : all) {
      if (Math.abs(one - tick) >= gap) continue;
      gap = Math.abs(one - tick);
      best = one;
      guide = one;
    }
    return best;
  }

  private void update(float px) {
    Drag d = drag;
    if (d == null) return;
    Project p = d.start;
    double at = tick(px);
    switch (d.kind) {
      case SCRUB:
        desk.scrub(snapped(at, -1, false));
        break;
      case MOVE: {
        double middle = at - d.grab;
        int all = 0, slot = 0, offset = 0;
        for (Clip clip : p.clips) if (desk.clips.contains(clip.id)) all += clip.duration();
        middle += all / 2.0;
        for (Clip clip : p.clips) {
          if (desk.clips.contains(clip.id)) continue;
          if (middle > offset + clip.duration() / 2.0 + (slot >= d.slot && d.slot >= 0 ? all : 0)) slot++;
          else break;
          offset += clip.duration();
        }
        d.slot = slot;
        ui.moving(0.1F);
        break;
      }
      case TRIM_START: {
        int index = p.clips.indexOf(p.clip(d.id));
        Clip clip = p.clips.get(index);
        double to = snapped(at, -1, true);
        int source = clip.start + (int) Math.round((to - p.clipStart(index)) * clip.speed.num / clip.speed.den);
        Project next = Edits.trim(p, d.id, source, clip.end);
        d.shiftFrom = index;
        d.shift = clip.duration() - next.clip(d.id).duration();
        desk.live(next);
        break;
      }
      case TRIM_END: {
        int index = p.clips.indexOf(p.clip(d.id));
        Clip clip = p.clips.get(index);
        double to = snapped(at, -1, true);
        desk.live(Edits.trim(p, d.id, clip.start, clip.start + (int) Math.round((to - p.clipStart(index)) * clip.speed.num / clip.speed.den)));
        break;
      }
      case TITLE: {
        Title title = p.title(d.id);
        int long_ = title.end - title.start;
        double from = at - d.grab, a = snapped(from, -1, true), near = guide, b = snapped(from + long_, -1, true) - long_;
        if (near >= 0 && (guide < 0 || Math.abs(a - from) <= Math.abs(b - from))) {
          guide = near;
          from = a;
        } else if (guide >= 0) from = b;
        int start = (int) Math.round(Math.max(0, Math.min(Math.max(0, p.duration() - long_), from)));
        desk.live(Edits.update(p, title.withEnd(start + long_).withStart(start)));
        break;
      }
      case TITLE_START: {
        Title title = p.title(d.id);
        desk.live(Edits.update(p, title.withStart((int) Math.round(Math.max(0, Math.min(title.end - 1, snapped(at, -1, true)))))));
        break;
      }
      case TITLE_END: {
        Title title = p.title(d.id);
        desk.live(Edits.update(p, title.withEnd((int) Math.round(Math.max(title.start + 1, Math.min(p.duration(), snapped(at, -1, true)))))));
        break;
      }
      case KEY: {
        int index = p.clips.indexOf(p.clip(d.id));
        Clip clip = p.clips.get(index);
        double to = snapped(at, -1, true);
        int source = clip.start + (int) Math.round((to - p.clipStart(index)) * clip.speed.num / clip.speed.den);
        source = Math.max(clip.start, Math.min(clip.end - 1, source));
        Project next = Edits.moveKey(p, d.id, d.tick, source);
        boolean moved = source == d.tick || next != p;
        if (moved) {
          desk.keyTick = source;
          desk.live(next);
        }
        break;
      }
      case MARQUEE: {
        double a = Math.min(at, d.grab), b = Math.max(at, d.grab);
        desk.nothing();
        desk.clips.addAll(d.before);
        for (int i = 0; i < p.clips.size(); i++) if (p.clipStart(i) < b && p.clipStart(i) + p.clips.get(i).duration() > a) desk.clips.add(p.clips.get(i).id);
        break;
      }
      case RANGE_START:
      case RANGE_END: {
        int to = (int) Math.round(Math.max(0, Math.min(p.duration(), snapped(at, -1, true))));
        boolean start = d.kind == Kind.RANGE_START;
        if (start ? to < p.range.end : to > p.range.start) desk.live(p.withRange(start ? new Span(to, p.range.end) : new Span(p.range.start, to)));
        break;
      }
      default:
    }
  }

  private void end() {
    Drag d = drag;
    if (d == null) return;
    double at = guide;
    drag = null;
    guide = -1;
    ui.moving(0.4F);
    switch (d.kind) {
      case SCRUB:
        desk.seek(at >= 0 ? at : desk.time());
        if (d.playing && desk.session != null) desk.session.play();
        break;
      case MOVE:
        if (d.slot >= 0) desk.edit(Edits.moveClips(d.start, new ArrayList<>(desk.clips), d.slot));
        break;
      case TRIM_START:
      case TRIM_END: {
        if (!desk.commit()) break;
        int index = desk.now().clips.indexOf(desk.now().clip(d.id));
        desk.seek(desk.now().clipStart(index) + (d.kind == Kind.TRIM_START ? 0 : desk.now().clips.get(index).duration() - 1));
        break;
      }
      case KEY: {
        desk.commit();
        int index = desk.now().clips.indexOf(desk.now().clip(d.id));
        desk.seek(desk.now().timelineTick(index, desk.keyTick));
        break;
      }
      case RANGE_START:
      case RANGE_END:
        desk.edit(Edits.range(desk.now(), desk.now().range));
        break;
      case MARQUEE:
        if (!desk.clips.isEmpty()) screen.selected();
        break;
      default:
        desk.commit();
    }
  }

  private void marquee() {
    float a = at(drag.grab), b = ui.mx;
    float x1 = Math.max(x, Math.min(a, b)), x2 = Math.min(x + w, Math.max(a, b));
    ui.fill(x1, clipTop - 1, x2 - x1, clipHeight + 2, 3, 0x334F8DFF);
    ui.outline(x1, clipTop - 1, x2 - x1, clipHeight + 2, 3, 0xA04F8DFF);
  }

  /**
   * Open a gap for something carried over the timeline.
   *
   * @return Whether it is over the clips.
   */
  boolean carry(float px, float py, int ticks) {
    if (ui == null || !ui.pointer(x, y, w, h) && !Ui.inside(x, y, w, h, px, py)) {
      dropSlot = -1;
      return false;
    }
    dropTicks = ticks;
    Project p = desk.now();
    double at = tick(px);
    int slot = 0, offset = 0;
    for (Clip clip : p.clips) {
      if (at <= offset + clip.duration() / 2.0 + (dropSlot >= 0 && slot >= dropSlot ? ticks : 0)) break;
      offset += clip.duration();
      slot++;
    }
    dropSlot = slot;
    ui.moving(0.1F);
    return true;
  }

  /**
   * Returns where the gap was open, or -1.
   */
  int drop() {
    int slot = dropSlot;
    dropSlot = -1;
    return slot;
  }

  private void menuClip(Clip clip, float px) {
    if (!desk.clips.contains(clip.id)) desk.selectClip(clip.id);
    int at = (int) Math.round(tick(px));
    boolean many = desk.clips.size() > 1;
    Menu menu = new Menu(screen).least(160);
    if (desk.missing(clip)) {
      menu.item("Find file", "search", null, true, () -> screen.relink(clip.source, ui.mx, ui.my));
      menu.line();
    }
    menu.item("Split here", "scissors", null, !many, () -> desk.split(at));
    menu.item("Duplicate", "copy", null, !many, () -> desk.duplicate(clip.id));
    menu.item("Copy", "copy", "Ctrl+C", true, desk::copy);
    menu.item("Paste", "plus", "Ctrl+V", Desk.holds(), desk::paste);
    menu.item("Show in folder", "folder", null, !desk.missing(clip), () -> screen.showFile(clip.source));
    menu.line();
    menu.danger(many ? T.n(desk.clips.size(), "Delete %d clip / Delete %d clips") : "Delete", "trash-2", "Del", desk::delete);
    screen.open(menu.at(ui.mx, ui.my));
  }

  private void menuTitle(Title title) {
    desk.selectTitle(title.id);
    screen.open(new Menu(screen).least(140).item("Edit text", "pencil", null, true, screen::editTitle).item("Copy", "copy", "Ctrl+C", true, desk::copy)
        .line().danger("Delete title", "trash-2", "Del", desk::delete).at(ui.mx, ui.my));
  }

  private void menuKey(Clip clip, CameraKey key, double tick) {
    desk.selectKey(clip.id, key.tick);
    screen.open(new Menu(screen).least(160).item("Go to key", "clock", null, true, () -> desk.seek(tick))
        .item("Use the current view", "video", null, desk.session != null, desk::takeView).item("Copy", "copy", "Ctrl+C", true, desk::copy).line()
        .danger("Delete key", "trash-2", "Del", desk::delete).at(ui.mx, ui.my));
  }

  private void menuEmpty(float px) {
    int at = (int) Math.round(Math.max(0, tick(px)));
    Project p = desk.now();
    boolean clips = !p.clips.isEmpty();
    Menu menu = new Menu(screen).least(190);
    menu.item("Add title here", "type", null, clips, () -> desk.addTitle(at));
    menu.item("Add camera key at playhead", "diamond-plus", "I", clips, desk::addKey);
    menu.item("Paste", "copy", "Ctrl+V", Desk.holds(), desk::paste);
    menu.line();
    menu.item("Cut out menus", "scissors", null, desk.menuTicks() > 0, desk::cutMenus);
    menu.line();
    menu.item("Video starts here", "chevron-first", null, clips && at < p.duration(), () -> desk.edit(Edits.range(p, new Span(at, p.range != null && p.range.end > at ? p.range.end : p.duration()))));
    menu.item("Video ends here", "chevron-last", null, clips && at > 0, () -> desk.edit(Edits.range(p, new Span(p.range != null && p.range.start < at ? p.range.start : 0, at))));
    menu.item("Whole project", "x", "Shift+X", p.range != null, () -> desk.edit(Edits.range(p, null)));
    screen.open(menu.at(ui.mx, ui.my));
  }
}
