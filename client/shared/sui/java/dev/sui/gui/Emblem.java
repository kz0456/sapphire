package dev.sui.gui;

import dev.sui.sapphire.Gfx;
import dev.sui.sapphire.Images;
import dev.sui.sapphire.Mark;
import dev.sui.sapphire.Soft;
import dev.sui.sapphire.Spring;
import dev.sui.sapphire.Theme;
import java.util.ArrayDeque;
import java.util.Iterator;
import net.minecraft.client.Minecraft;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;

/**
 * The logo that leaps from its place on one screen to its place on the next.
 *
 * <p>Each screen says where its logo belongs with {@link #at} in every frame. Once it rests there, the screen draws it
 * like any other icon. On the way, it is drawn here after everything else. Nothing has a start or an end time, so
 * changing the screen halfway only gives it a new target.
 */
public final class Emblem {
  /**
   * What the logo is on a screen: itself, the camera of Clips, the play button, or nothing at all.
   */
  public enum Kind { LOGO, CAMERA, PLAY, NONE }

  /**
   * A place for the logo in device pixels, where {@code size} is the side of the picture.
   */
  private static final class Place {
    final Object screen;
    final Kind kind;
    final boolean shadow;
    double x, y, size;

    Place(Object screen, Kind kind, double x, double y, double size, boolean shadow) {
      this.screen = screen;
      this.kind = kind;
      this.x = x;
      this.y = y;
      this.size = size;
      this.shadow = shadow;
    }
  }

  private static final ResourceLocation LOGO = new ResourceLocation("sapphire", "ui/logo.png"),
      SHADOW = new ResourceLocation("sapphire", "ui/logo-shadow.png");
  private static final double TURN = Math.PI * 2;

  /**
   * How much of its square an icon fills, as the sheet of {@link Glyphs} has a small space around each.
   */
  private static final double ICON = 0.892;

  /**
   * How many seconds of its way the trail shows.
   */
  private static final double TRAIL = 0.07;

  /**
   * How long it remembers its place when nothing draws it, and the most that a single frame counts for.
   */
  private static final long FORGOTTEN = 700_000_000L, FRAME = 50_000_000L;

  private static final Spring x = new Spring(0, 12, 0.8), y = new Spring(0, 12.5, 0.64), size = new Spring(0, 11, 0.66),
      stretchX = new Spring(0, 23, 0.42), stretchY = new Spring(0, 23, 0.42), roll = new Spring(0, 12, 0.72), gap = new Spring(0, 15, 0.7),
      camera = new Spring(0, 15, 1), fuse = new Spring(0, 12, 1), shadow = new Spring(0, 22, 1), glow = new Spring(0, 9, 1),
      press = new Spring(0, 12, 1);

  /**
   * How many seconds the way between the camera and the play button takes, and how long it needs to become a whole one of
   * them again when it has to go elsewhere.
   */
  private static final double GLIDE = 0.38, SETTLE = 0.09;

  /**
   * The place it is at or heading to, and the one before, which are null while no screen has one.
   */
  private static Place place, before;
  private static boolean landed = true, asked, still, playing, hidden;

  /**
   * Whether it is drawn in one piece, as the camera, the play button or something between them, and until when.
   */
  private static boolean gliding;
  private static double glidesUntil;
  private static double turnBefore, landAt, hitAt = -9, leftAt = -1;

  /**
   * The throw that carries it through the air: when and how fast it went up, and what pulls it down.
   */
  private static double thrownAt, thrown, pull, bounce, highest;

  /**
   * The time of its own clock in seconds, which never skips more than 50 ms of a stall.
   */
  private static double time;
  private static long frameAt, beganAt, unseen;
  private static int turns;
  private static double scale = 1;
  private static final ArrayDeque<double[]> trail = new ArrayDeque<>();
  private static final Mark mark = new Mark();

  private Emblem() {}

  /**
   * Invoked at the start of every frame of the game.
   */
  public static void frame() {
    long now = UiClock.nanos();
    // nobody could miss it in a frame that only took long, such as one that loads resource packs
    unseen += Math.max(0, Math.min(FRAME, now - beganAt));
    beganAt = now;
  }

  /**
   * Say where the logo belongs on this screen.
   *
   * @param screen What the place belongs to. The logo only moves when this changes.
   * @param cx The middle in device pixels.
   * @param side The side of its picture in device pixels, or of the plate for the play button.
   * @return Whether it rests there, in which case the screen draws it after {@link #beneath}.
   */
  public static boolean at(Object screen, Kind kind, double cx, double cy, double side, boolean shaded) {
    asked = true;
    tick();
    ScreenFade.nothingUnder();
    scale = Math.max(0.2, Math.min(Minecraft.getMinecraft().displayWidth / 1920.0, Minecraft.getMinecraft().displayHeight / 1080.0));
    double full = kind == Kind.CAMERA ? side * ICON / Mark.CAMERA : kind == Kind.PLAY ? side / Mark.BUTTON : side;
    Place next = new Place(screen, kind, cx, cy, full, shaded);
    if (place == null) {
      if (Minecraft.getMinecraft().theWorld == null || still || kind == Kind.NONE) settle(next);
      else {
        // it pops out of the crosshair
        settle(new Place("game", Kind.NONE, Minecraft.getMinecraft().displayWidth / 2.0, Minecraft.getMinecraft().displayHeight / 2.0, 0, false));
        fly(next);
      }
    } else if (!place.screen.equals(screen) || place.kind != kind) {
      if (still || gone(place) && kind == Kind.NONE) settle(next);
      else fly(next);
    } else if (landed && calm()) settle(next);
    else {
      // the place itself moved, such as with the size of the window
      x.shift(cx - place.x);
      y.shift(cy - place.y);
      size.shift(full - place.size);
      place = next;
    }
    still = false;
    return resting();
  }

  /**
   * Invoked by a screen right before it draws the logo itself.
   *
   * <p>This remembers what is under it, for when the logo leaves and the rest fades.
   */
  public static void beneath() {
    ScreenFade.under(box());
  }

  /**
   * Set whether the logo cannot be seen at its place, in which case it grows from nothing when it leaves.
   */
  public static void hidden(boolean on) {
    hidden = on;
  }

  /**
   * Returns how far something on the new screen still is from its place, from 1 to 0 and slightly past it.
   *
   * <p>This is 0 if the logo did not fly here.
   */
  public static double away(double rate, double damping) {
    return leftAt < 0 ? 0 : 1 + new Spring(0, rate, damping).from(0, 0, 0).to(-1, 0).at(time - leftAt);
  }

  /**
   * Returns the time of the clock all of this moves with, in seconds.
   */
  static double time() {
    tick();
    return time;
  }

  /**
   * Whether a screen has a place for it in this frame.
   */
  static boolean expected() {
    return place != null && asked;
  }

  /**
   * Returns what it is on the current screen, or null.
   */
  public static Kind kind() {
    return place == null ? null : place.kind;
  }

  /**
   * Say that the next screen comes without any motion of the logo.
   */
  public static void still() {
    still = true;
    place = null;
    landed = true;
    trail.clear();
  }

  /**
   * Take off from another place than the one it rested at, such as a button that leads to the next screen.
   */
  public static void from(Kind kind, double cx, double cy, double side) {
    ScreenFade.nothingUnder();
    settle(new Place("button", kind, cx, cy, kind == Kind.CAMERA ? side * ICON / Mark.CAMERA : side, false));
  }

  /**
   * Set whether the play button shows the sign for pause.
   */
  public static void playing(boolean on) {
    playing = on;
  }

  /**
   * Returns the middle and half the width of the square that a panel grows out of, in device pixels.
   */
  static double[] seed() {
    return new double[] {x.at(time), height(), Math.max(6 * scale, size.at(time) * 0.44)};
  }

  /**
   * Whether it is on its way, or has just arrived and still bounces.
   */
  public static boolean moving() {
    return place != null && !resting();
  }

  /**
   * Whether it is on its way and has not landed yet.
   */
  public static boolean flying() {
    return place != null && !landed;
  }

  /**
   * Whether it is drawn here and must not be part of the picture of the last screen.
   */
  static boolean shown() {
    return place != null && !(gone(place) && landed);
  }

  /**
   * Returns the seconds since it hit its place, for the light that runs around the panel.
   */
  static double sinceHit() {
    return place == null || gone(place) ? 9 : time - hitAt;
  }

  private static boolean gone(Place at) {
    return at.kind == Kind.NONE;
  }

  private static boolean resting() {
    return landed && calm() && !ScreenFade.running();
  }

  private static boolean calm() {
    return time - hitAt > 0.75;
  }

  private static void tick() {
    long now = UiClock.nanos();
    if (now == frameAt) return;
    // it has not been on screen for a while, so it does not come from there
    if (unseen > FORGOTTEN) {
      place = null;
      landed = true;
      trail.clear();
    }
    time += Math.max(0, Math.min(FRAME, now - frameAt)) / 1.0e9;
    frameAt = now;
    unseen = 0;
    if (!landed && time >= landAt) land(landAt);
  }

  private static void settle(Place next) {
    place = before = next;
    landed = true;
    hitAt = time - 9;
    leftAt = -1;
    hidden = false;
    thrown = 0;
    gliding = false;
    x.set(next.x);
    y.set(next.y);
    size.set(next.size);
    form(next);
    trail.clear();
  }

  /**
   * Give the halves the form they have when they rest at a place.
   */
  private static void form(Place at) {
    roll.set(at.kind == Kind.PLAY ? Math.PI / 4 : 0);
    camera.set(at.kind == Kind.CAMERA ? 1 : 0);
    fuse.set(at.kind == Kind.PLAY ? 1 : 0);
    shadow.set(at.shadow ? 1 : 0);
    for (Spring s : new Spring[] {stretchX, stretchY, gap, glow}) s.set(0);
  }

  /**
   * Whether it is the camera or the play button and heads to the other one, which is a small step that is seen often.
   */
  private static boolean glides(Place next, double t) {
    if (place.kind != Kind.PLAY && next.kind != Kind.PLAY) return false;
    if (next.kind != Kind.PLAY && next.kind != Kind.CAMERA) return false;
    if (whole(t)) return glidesUntil == Double.MAX_VALUE;
    return place.kind == Kind.PLAY ? fuse.at(t) > 0.9 : place.kind == Kind.CAMERA && camera.at(t) > 0.9;
  }

  private static boolean whole(double t) {
    return gliding && t < glidesUntil;
  }

  /**
   * Slide to the next place in one piece, where all of it moves and changes together.
   */
  private static void glide(Place next) {
    double t = time;
    if (!whole(t)) press.set(place.kind == Kind.PLAY ? 1 : 0);
    gliding = true;
    glidesUntil = Double.MAX_VALUE;
    x.ease(next.x, t, GLIDE);
    y.ease(next.y, t, GLIDE);
    size.ease(next.size, t, GLIDE);
    press.ease(next.kind == Kind.PLAY ? 1 : 0, t, GLIDE);
    form(next);
    trail.clear();
    before = place;
    place = next;
    landed = false;
    landAt = t + GLIDE;
  }

  /**
   * Returns the height and the speed of the throw, a free fall that bounces off the place below.
   */
  private static double[] air(double at) {
    double d = at - thrownAt, v = thrown;
    if (v == 0) return new double[2];
    for (int i = 0; i < 6; i++) {
      double hit = 2 * v / pull;
      if (d < hit) return new double[] {v * d - pull * d * d / 2, v - pull * d};
      d -= hit;
      v = Math.min(v * bounce, Math.sqrt(2 * pull * highest));
      if (v < 90 * scale) break;
    }
    return new double[2];
  }

  private static double height() {
    return y.at(time) - air(time)[0];
  }

  /**
   * Stretch it along a direction, or flatten it if {@code by} is negative.
   */
  private static void stretch(double dx, double dy, double by, double at) {
    double far = Math.max(1e-6, dx * dx + dy * dy);
    stretchX.kick(by * (dx * dx - dy * dy) / far, at);
    stretchY.kick(by * 2 * dx * dy / far, at);
  }

  private static double clamp(double v, double low, double high) {
    return Math.max(low, Math.min(high, v));
  }

  private static double nearest(double angle) {
    return Math.round(angle / TURN) * TURN;
  }

  /**
   * Set off to another place from wherever it is now.
   */
  private static void fly(Place next) {
    double t = time;
    Place was = place;
    boolean midway = !landed, gone = gone(next), popping = gone(was) && !midway, play = next.kind == Kind.PLAY;
    double[] air = air(t);
    if (air[0] != 0 || air[1] != 0) y.from(y.at(t) - air[0], y.speed(t) - air[1], t);
    thrown = 0;
    double dx = next.x - x.at(t), dy = next.y - y.at(t), far = Math.hypot(dx, dy), way = dx < 0 ? -1 : 1, angle = roll.at(t), turnWas = roll.target();
    boolean back = midway && before != null && before.screen.equals(next.screen);
    // all lengths below are for a window of 1920 x 1080
    double s = scale;
    if (hidden) size.set(0);
    hidden = false;
    leftAt = t;
    // the ring of the last place is over
    hitAt = t - 9;
    if (glides(next, t)) {
      glide(next);
      return;
    }
    // the halves take over as soon as it is a whole camera or play button again
    double apart = t;
    if (midway && whole(t)) {
      apart = glidesUntil = Math.min(glidesUntil, t + SETTLE);
      press.ease(was.kind == Kind.PLAY ? 1 : 0, t, Math.max(0.001, apart - t));
    } else gliding = false;
    camera.to(next.kind == Kind.CAMERA ? 1 : 0, apart, gone ? 30 : 15, 1);

    // one turn in its plane: along the way, with the halves wide apart, or against the way, each in its turn
    int style = midway || gone || popping || play ? 0 : turns++ % 3;
    double turn;
    if (back) turn = turnBefore;
    else if (play) {
      double step = Math.PI / 2, off = Math.PI / 4, share = (angle + way * (midway ? 0.3 : 2.2) - off) / step;
      turn = off + step * (way > 0 ? Math.ceil(share - 0.001) : Math.floor(share + 0.001));
    } else if (midway || gone) turn = nearest(angle + clamp(roll.speed(t) * 0.07, -1.6, 1.6));
    else turn = nearest(angle + (style == 2 ? -way : way) * TURN);
    turnBefore = turnWas;
    roll.to(turn, apart, gone ? 24 : popping ? 11 : 12, gone ? 1 : play ? 0.6 : 0.72);
    fuse.to(play ? 1 : 0, apart, play ? 11 : 26, 1);
    shadow.to(next.shadow ? 1 : 0, t);
    gap.to(gone ? 0 : style == 1 ? 0.3 : 0.1, apart, 15, 0.7);
    boolean big = next.size > 80 * s;
    size.to(next.size, t, gone ? 34 : popping ? 17 : big ? 14 : 15, gone ? 1 : 0.62);
    landed = false;
    landAt = 0;

    if (play) {
      // a flat arc with a catch at the end
      boolean tall = Math.abs(dy) > 400 * s;
      x.to(next.x, t, 11.2, 0.8);
      y.to(next.y, t, tall ? 12.4 : 11.6, tall ? 0.88 : 0.64);
      if (!midway) {
        boolean climb = dy < -400 * s;
        y.kick(climb ? 0 : dy > 400 * s ? -1500 * s : -(far < 60 * s ? 500 * s : clamp(1100 * s + far * 3.5, 1100 * s, 3900 * s)), t);
        if (climb) x.kick(way * -1300 * s, t);
        size.kick((was.size < 50 * s ? 1100 : 1150) * s, t);
        glow.kick(9, t);
        stretch(x.speed(t) + dx, y.speed(t) + dy, 4, t);
      }
    } else {
      double distance = clamp((far / s - 500) / 700, 0, 1);
      distance = distance * distance * (3 - 2 * distance);
      double rate = gone ? 26 : popping ? 18.5 : 13.7 + 1.3 * distance;
      x.to(next.x, t, next.kind == Kind.CAMERA && !gone ? 25 : rate, gone ? 1 : Spring.damping(5, dx / s));
      if (next.kind == Kind.CAMERA && !gone) y.to(next.y, t, dy < -500 * s ? 16 : 14.5, Spring.damping(8, dy / s));
      else y.to(next.y, t, rate, gone ? 1 : Spring.damping(5, dy / s));
      if (!gone && far > 30 * s) {
        if (next.kind != Kind.CAMERA) leap(next, t, dy, far, distance, popping);
        if (!midway) {
          stretch(dx, dy, 4, t);
          if (!popping) size.kick((was.kind == Kind.CAMERA ? 500 : 1100) * s, t);
          glow.kick(popping ? 5 : 9, t);
        }
      }
    }
    before = was;
    place = next;
    if (landAt == 0) landAt = arrival(next, t, far);
  }

  /**
   * Throw it up, as high as it takes to fall into its place without crossing the words beside it.
   */
  private static void leap(Place next, double t, double dy, double far, double distance, boolean popping) {
    double s = scale, air = (popping ? 0.24 : 0.34 + 0.08 * distance), rising = Math.max(0, -y.speed(t));
    double least = popping ? 30 * s : dy > 400 * s ? 70 * s : clamp(far * 0.34, 44 * s, 190 * s), high = least, best = 1e9;
    boolean header = next.size < 80 * s;
    // the large one only rises as far as the window goes
    for (double h = least; !header && h >= 0; h -= 10 * s) {
      double v = Math.max(0, 4 * h / air - rising), g = 2 * v / air;
      boolean inside = true;
      for (double d = 0.03; inside && d < air; d += 0.006) inside = y.at(t + d) - v * d + g * d * d / 2 > size.at(t + d) * 0.5 + 4 * s;
      high = h;
      if (inside) break;
    }
    for (double h = least; header && h < 560 * s; h += 14 * s) {
      double cost = (h - least) / s * 0.05, v = Math.max(0, 4 * h / air - rising), g = 2 * v / air;
      for (double d = 0.03; d < air; d += 0.006) {
        double gx = x.at(t + d), gy = y.at(t + d) - v * d + g * d * d / 2, r = size.at(t + d) * 0.44;
        // it stays inside the window
        if (gy < r + 8 * s) cost += 4;
        if (gx + r > next.x + 40 * s && gx - r < next.x + 471 * s && Math.abs(gy - next.y) < r + 16 * s) cost += 6 * clamp((d - 0.02) / 0.07, 0, 1);
      }
      if (cost < best - 0.001) {
        best = cost;
        high = h;
      }
    }
    // in the air it only gets the speed it lacks, so that pressing Escape again and again does not add up
    double v = Math.max(0, 4 * high / air - rising);
    if (v <= 120 * s) return;
    thrownAt = t;
    thrown = v;
    pull = 2 * v / air;
    bounce = popping ? 0.34 : 0.44;
    highest = (next.size > 80 * s ? 24 : 15) * s;
    landAt = t + air;
  }

  /**
   * Returns when it comes closest to its place for the first time.
   */
  private static double arrival(Place next, double t, double far) {
    if (far < 2) return t + 0.1;
    double least = 1e9, at = t + 0.9;
    for (double d = 0.03; d < 0.9; d += 0.002) {
      double left = Math.hypot(x.at(t + d) - next.x, y.at(t + d) - next.y);
      if (left < least) {
        least = left;
        at = t + d;
      } else if (least < Math.max(14 * scale, far * 0.1) && left > least + 0.2 * scale) break;
      if (left < 5 * scale) break;
    }
    return at;
  }

  /**
   * Hit the place: the halves clack shut and the logo flattens for a moment.
   */
  private static void land(double t) {
    landed = true;
    if (gliding && glidesUntil == Double.MAX_VALUE) return;
    hitAt = t;
    if (gone(place)) {
      gap.to(0, t, 40, 1);
      return;
    }
    gap.to(0, t, 38, 0.3);
    stretch(0, 1, -4.5, t);
    roll.to(roll.target(), t, 15, 0.5);
    if (place.kind != Kind.PLAY) {
      size.to(place.size, t, 24, 0.5);
      return;
    }
    x.kick(-0.6 * x.speed(t), t).to(place.x, t, 27, 0.5);
    y.kick(-0.6 * y.speed(t), t).to(place.y, t, 27, 0.46);
    size.to(place.size, t, 23, 0.42).kick(place.size * 3, t);
  }

  /**
   * Returns what it covers in device pixels, as the left, top, right and bottom edge.
   */
  private static double[] box() {
    double full = Math.max(0, size.at(time)), side = full * (shadow.at(time) > 0.01 ? 0.75 : 0.5) + 2;
    // other buttons are right next to it
    if (place.kind == Kind.PLAY) side = full * Mark.BUTTON / 2 + 1;
    double cx = x.at(time), cy = height();
    if (!resting()) {
      side = Math.max(side, full * 0.9 + 3);
      if (!gone(place) && glow.at(time) > 0.01) side = Math.max(side, 90 * scale + full * 1.5);
    }
    double[] out = {cx - side, cy - side, cx + side, cy + side};
    if (!gone(place) && (!landed || time - hitAt < TRAIL))
      for (double[] p : trail) {
        out[0] = Math.min(out[0], p[1] - p[3] / 2);
        out[1] = Math.min(out[1], p[2] - p[3] / 2);
        out[2] = Math.max(out[2], p[1] + p[3] / 2);
        out[3] = Math.max(out[3], p[2] + p[3] / 2);
      }
    return out;
  }

  /**
   * Invoked after everything else on a screen was drawn.
   *
   * @param held Whether the last picture of a screen that already stopped is shown.
   */
  static void finish(boolean held) {
    if (place == null) return;
    tick();
    if (!asked && !held) {
      place = null;
      return;
    }
    asked = false;
    if (resting() || gone(place) && landed) return;
    if (!whole(time)) trail.addLast(new double[] {time, x.at(time), height(), Math.max(0, size.at(time))});
    for (Iterator<double[]> all = trail.iterator(); all.hasNext() && all.next()[0] < time - TRAIL; ) all.remove();
    ScreenFade.under(box());
    boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
    if (cull) GL11.glDisable(GL11.GL_CULL_FACE);
    Gfx.push();
    Gfx.scale(1F / Gfx.guiScale());
    try {
      draw();
    } finally {
      Gfx.pop();
      if (cull) GL11.glEnable(GL11.GL_CULL_FACE);
    }
  }

  private static void draw() {
    double cx = x.at(time), cy = height(), full = Math.max(0, size.at(time));
    if (!gone(place)) {
      trail(cx, cy);
      light(cx, cy, full);
      ring();
    }
    float dark = (float) shadow.at(time);
    if (dark > 0.01F) {
      float wide = (float) full * 1.5F;
      GL11.glAlphaFunc(516, 0);
      // this stretches the picture of where it rests, as making one for each size on the way would take too long
      double rests = place.shadow || before == null ? place.size : before.size;
      if (wide > 0) Images.draw(SHADOW, (float) cx - wide / 2, (float) cy - wide / 2, wide, (float) Math.max(8, rests * 1.5) / wide, Math.round(255 * dark) << 24 | 0xFFFFFF);
      GL11.glAlphaFunc(516, 0.1F);
    }
    if (landed && calm() && place.kind == Kind.LOGO) {
      float side = Math.round(place.size);
      Images.draw(LOGO, Math.round(place.x - side / 2), Math.round(place.y - side / 2), side, 1, -1);
      return;
    }
    mark.x = cx;
    mark.y = cy;
    mark.size = full;
    mark.roll = roll.at(time);
    mark.gap = Math.abs(gap.at(time));
    mark.fuse = clamp(fuse.at(time), 0, 1);
    mark.camera = clamp(camera.at(time), 0, 1);
    mark.stretchX = stretchX.at(time);
    mark.stretchY = stretchY.at(time);
    mark.press = whole(time) ? press.at(time) : -1;
    mark.alpha = gone(place) ? clamp(full / (12 * scale), 0, 1) : 1;
    mark.playing = playing;
    mark.draw(1);
  }

  /**
   * Fly to another place for a single picture that something covers, and rest here again.
   *
   * <p>The first real flight then finds all it needs ready and does not stutter.
   *
   * @param cx The middle of the other place in device pixels.
   */
  public static void rehearse(double cx, double cy, double side) {
    Place here = place;
    int turn = turns;
    double now = time;
    fly(new Place("rehearsal", Kind.LOGO, cx, cy, side, true));
    for (; time < now + 0.1; time += 0.01) trail.addLast(new double[] {time, x.at(time), height(), size.at(time)});
    Gfx.push();
    Gfx.scale(1F / Gfx.guiScale());
    draw();
    land(time);
    draw();
    Gfx.pop();
    time = now;
    turns = turn;
    settle(here);
  }

  /**
   * Draw the trail, which is fainter and thinner the longer ago the logo was there.
   */
  private static void trail(double cx, double cy) {
    if (trail.size() < 3) return;
    double[] first = trail.peekFirst();
    double run = Math.hypot(cx - first[1], cy - first[2]);
    if (run < 6 * scale) return;
    double strong = clamp(run / TRAIL / (1100 * scale), 0, 1) * 0.36;
    float r = (Theme.ACCENT >> 16 & 255) / 255F, g = (Theme.ACCENT >> 8 & 255) / 255F, b = (Theme.ACCENT & 255) / 255F;
    double[] last = null;
    float[] edge = null;
    Gfx.beginColor();
    for (double[] p : trail) {
      if (last != null) {
        double far = Math.hypot(p[1] - last[1], p[2] - last[2]);
        if (far < 0.05) continue;
        double share = clamp(1 - (time - p[0]) / TRAIL, 0, 1), wide = p[3] * 0.34 * share, nx = -(p[2] - last[2]) / far * wide, ny = (p[1] - last[1]) / far * wide;
        float[] now = {(float) (p[1] + nx), (float) (p[2] + ny), (float) (p[1] - nx), (float) (p[2] - ny), (float) (strong * share * share)};
        if (edge != null) {
          float mx = (edge[0] + edge[2]) / 2, my = (edge[1] + edge[3]) / 2, tx = (now[0] + now[2]) / 2, ty = (now[1] + now[3]) / 2;
          // soft on both sides
          for (int side = 0; side < 4; side += 2) {
            Gfx.vertex(mx, my, r, g, b, edge[4]);
            Gfx.vertex(edge[side], edge[side + 1], r, g, b, edge[4] * 0.5F);
            Gfx.vertex(now[side], now[side + 1], r, g, b, now[4] * 0.5F);
            Gfx.vertex(tx, ty, r, g, b, now[4]);
          }
        }
        edge = now;
      }
      last = p;
    }
    Gfx.endColor();
  }

  private static void light(double cx, double cy, double full) {
    double shine = clamp(glow.at(time), 0, 1);
    if (shine < 0.01) return;
    Soft.glow((float) cx, (float) cy, (float) (90 * scale + full * 1.5), Theme.ACCENT, (float) (0.3 * shine));
  }

  /**
   * Draw the ring that spreads from where it hit.
   */
  private static void ring() {
    double since = time - hitAt;
    if (since < 0 || since > 0.6 || place.kind == Kind.CAMERA) return;
    boolean big = place.size > 80 * scale;
    double t = 1 - Math.pow(1 - clamp(since / (big ? 0.55 : 0.38), 0, 1), big ? 2 : 3), r = place.size * 0.44 * (1 + (big ? 0.55 : 0.9) * t);
    double seen = (big ? 0.8 : 0.6) * (1 - t), wide = (3 - 2.5 * t) * scale;
    int color = big ? 0xCDE1FF : Theme.ACCENT_SOFT;
    if (place.kind == Kind.PLAY) {
      float side = (float) (r * 1.48);
      Soft.outline((float) place.x - side / 2, (float) place.y - side / 2, side, side, (float) (10 * scale + r * 0.1), (float) Math.max(1, wide),
          Math.round(255 * (float) seen) << 24 | color);
    } else Mark.diamond(place.x, place.y, r, wide, color, seen, 1);
  }
}
