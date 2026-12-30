package dev.replay.play;

import dev.replay.adapter.ViewSample;
import java.util.ArrayList;
import java.util.List;

/**
 * The recorded camera and mouse pointer between their samples.
 *
 * <p>Times are in ticks, where 5.25 is a quarter after tick 5 ended.
 */
final class ViewTrack {
  private static final class View {
    double time;
    final ViewSample is = new ViewSample();
  }

  private static final class Cursor {
    double time;
    float x, y;
    int guiScale;
  }

  /**
   * How many times longer than the one beside it a gap has to be to have had samples left out, which means it was
   * straight.
   */
  private static final double STRAIGHT = 2.5;

  /**
   * The most ticks in a row that ended with a wrong sample and had no frame.
   */
  private static final int UNSEEN = 4;

  private final List<View> views = new ArrayList<>();
  private final List<Cursor> cursors = new ArrayList<>();

  void clear() {
    views.clear();
    cursors.clear();
  }

  void add(double time, ViewSample s) {
    View v = new View();
    v.time = views.isEmpty() ? time : Math.max(time, views.get(views.size() - 1).time);
    v.is.copyFrom(s);
    views.add(v);
    repair(views.size() - 2);
  }

  /**
   * Repairs recordings made before 2026.12.25.
   *
   * <p>Those ended a tick with samples that no frame ever showed. These are the FOV of the settings in the middle of a
   * zoom, sometimes for a few ticks in a row, and the new view with the old freelook direction. Both have a right
   * sample on each side.
   */
  private void repair(int i) {
    if (i < 0) return;
    ViewSample a = i > 0 ? views.get(i - 1).is : null, b = views.get(i).is, c = views.get(i + 1).is;
    // this is from a later version
    if (b.handFov > 0) return;
    if (b.fov == PlayScene.fovSetting && c.fov > 0 && c.fov != b.fov) repairFov(i, c.fov);
    if (a == null || a.perspective == b.perspective || !turned(b) || turned(c)) return;
    if (a.yawOffset != b.yawOffset || a.pitchOffset != b.pitchOffset) return;
    b.perspective = a.perspective;
  }

  /**
   * Repair the FOV of all samples from {@code last} back to the last right one.
   *
   * <p>A real return to the setting is longer, or barely changes anything.
   */
  private void repairFov(int last, float after) {
    float base = views.get(last).is.fov;
    double end = views.get(last + 1).time;
    int first = last;
    while (first > 0 && views.get(first - 1).is.fov == base) first--;
    if (first == 0) {
      if (last == 0) views.get(0).is.fov = after;
      return;
    }
    View right = views.get(first - 1);
    if (end - right.time > UNSEEN) return;
    for (int i = first; i <= last; i++) {
      View v = views.get(i);
      v.is.fov = end > right.time ? (float) (right.is.fov + (after - right.is.fov) * (v.time - right.time) / (end - right.time)) : after;
    }
  }

  private static boolean turned(ViewSample s) {
    return s.yawOffset != 0 || s.pitchOffset != 0;
  }

  void cursor(double time, float x, float y, int guiScale) {
    Cursor c = new Cursor();
    c.time = cursors.isEmpty() ? time : Math.max(time, cursors.get(cursors.size() - 1).time);
    c.x = x;
    c.y = y;
    c.guiScale = guiScale;
    cursors.add(c);
  }

  /**
   * Forget what no picture from this time on needs.
   */
  void forget(double time) {
    int keep = 0;
    while (keep + 3 < views.size() && views.get(keep + 2).time < time) keep++;
    if (keep > 32) views.subList(0, keep).clear();
    keep = 0;
    while (keep + 2 < cursors.size() && cursors.get(keep + 1).time < time) keep++;
    if (keep > 32) cursors.subList(0, keep).clear();
  }

  /**
   * Fill {@code out} except for its cursor.
   *
   * @return Whether anything is known yet.
   */
  boolean at(double time, ViewSample out) {
    pointer(time, out);
    int n = views.size();
    if (n == 0) return false;
    int i = n - 1;
    while (i > 0 && views.get(i).time > time) i--;
    View b = views.get(i), c = i + 1 < n ? views.get(i + 1) : b;
    double length = c.time - b.time;
    fill(out, b.is);
    if (length <= 0 || time <= b.time) return true;
    View a = i > 0 ? views.get(i - 1) : null, d = i + 2 < n ? views.get(i + 2) : null;
    double s = Math.min(1, (time - b.time) / length);
    boolean curved = !left(length, a == null ? 0 : b.time - a.time) && !left(length, d == null ? 0 : d.time - c.time);
    if (!curved) a = d = null;
    out.yaw = turn(a, b, c, d, s, true, false);
    out.pitch = turn(a, b, c, d, s, false, false);
    // another view, or the end of freelook, is a cut with nothing in between
    if (b.is.perspective != c.is.perspective || turned(b.is) && !turned(c.is)) return true;
    if (turned(b.is) || turned(c.is)) {
      out.yawOffset = turn(a, b, c, d, s, true, true) - out.yaw;
      out.pitchOffset = turn(a, b, c, d, s, false, true) - out.pitch;
    }
    out.fov = between(b.is.fov, c.is.fov, s);
    out.handFov = between(b.is.handFov, c.is.handFov, s);
    out.orbit = between(b.is.orbit, c.is.orbit, s);
    out.bob = between(b.is.bob, c.is.bob, s);
    out.handBob = between(b.is.handBob, c.is.handBob, s);
    return true;
  }

  private static boolean left(double length, double beside) {
    return beside > 0 && length > beside * STRAIGHT;
  }

  /**
   * Interpolate a value that uses 0 for unknown.
   *
   * <p>There is nothing in between if either side is unknown.
   */
  private static float between(float b, float c, double s) {
    return b <= 0 || c <= 0 ? b : (float) (b + (c - b) * s);
  }

  private static float turn(View a, View b, View c, View d, double s, boolean yaw, boolean camera) {
    double vb = angle(b, yaw, camera), vc = near(angle(c, yaw, camera), vb);
    double va = a == null ? 0 : near(angle(a, yaw, camera), vb), vd = d == null ? 0 : near(angle(d, yaw, camera), vc);
    return (float) smooth(va, vb, vc, vd, a, b, c, d, s);
  }

  private static double angle(View v, boolean yaw, boolean camera) {
    if (yaw) return camera ? v.is.yaw + v.is.yawOffset : v.is.yaw;
    return camera ? v.is.pitch + v.is.pitchOffset : v.is.pitch;
  }

  /**
   * Returns an angle without whole turns away from another.
   *
   * <p>A server that turns the player may write the same direction whole turns away.
   */
  private static double near(double angle, double to) {
    return Math.abs(angle - to) > 180 ? to + Turn.wrap(angle - to) : angle;
  }

  private void pointer(double time, ViewSample out) {
    int n = cursors.size();
    if (n == 0) return;
    int i = n - 1;
    while (i > 0 && cursors.get(i).time > time) i--;
    Cursor a = cursors.get(i), b = i + 1 < n ? cursors.get(i + 1) : a;
    double length = b.time - a.time, s = length <= 0 || length > 2 ? 0 : Math.max(0, Math.min(1, (time - a.time) / length));
    out.cursorX = (float) (a.x + (b.x - a.x) * s);
    out.cursorY = (float) (a.y + (b.y - a.y) * s);
    out.guiScale = a.guiScale;
  }

  /**
   * Fill the cursor, which has its own times.
   */
  private static void fill(ViewSample out, ViewSample v) {
    boolean cursor = out.cursor;
    float x = out.cursorX, y = out.cursorY;
    int scale = out.guiScale;
    out.copyFrom(v);
    out.cursor = cursor;
    out.cursorX = x;
    out.cursorY = y;
    out.guiScale = scale;
  }

  /**
   * Interpolate between {@code vb} and {@code vc} with a cubic that never overshoots.
   *
   * <p>It is flat where the direction turns and at most 3 times the slope beside it.
   */
  private static double smooth(double va, double vb, double vc, double vd, View a, View b, View c, View d, double s) {
    double length = c.time - b.time, slope = (vc - vb) / length;
    double from = a == null || b.time <= a.time ? slope : tangent((vb - va) / (b.time - a.time), slope);
    double to = d == null || d.time <= c.time ? slope : tangent(slope, (vd - vc) / (d.time - c.time));
    double s2 = s * s, s3 = s2 * s;
    return vb + (3 * s2 - 2 * s3) * (vc - vb) + (s3 - 2 * s2 + s) * from * length + (s3 - s2) * to * length;
  }

  private static double tangent(double before, double after) {
    if (before * after <= 0) return 0;
    double middle = (before + after) / 2, most = 3 * Math.min(Math.abs(before), Math.abs(after));
    return Math.max(-most, Math.min(most, middle));
  }
}
