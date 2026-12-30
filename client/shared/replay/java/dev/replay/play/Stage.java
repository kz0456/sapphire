package dev.replay.play;

import dev.replay.adapter.Adapters;
import dev.replay.adapter.OutboundSink;
import dev.replay.adapter.PlayerSnapshot;
import dev.replay.adapter.ScreenState;
import dev.replay.adapter.WireAdapter;
import dev.replay.adapter.WorldState;
import dev.replay.api.ReplayError;
import dev.replay.format.ByteReader;
import dev.replay.format.EntryCodec;
import dev.replay.format.LogType;
import dev.replay.format.ReplayFile;
import dev.replay.format.StateData;
import dev.sapphire.replay.HudValues;
import dev.sapphire.replay.ReplayState;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import net.minecraft.client.Minecraft;

/**
 * The replay world of one file. Reaches a tick by running ticks or by jumping to a stored state.
 *
 * <p>A position of {@code (tick, partial)} means that the ticks up to {@code tick} have run and that the picture is
 * {@code partial} of the way to the next. Must be used from the client thread.
 */
final class Stage {
  /**
   * The ticks between two checkpoints, while playing and around the playhead while going backwards.
   */
  private static final int FAR = 200, NEAR = 20;

  /**
   * How many ticks before the target effects begin to matter, and how many a click counter looks back.
   */
  private static final int EFFECTS = 40, CLICKS = 20;
  private static final int MAX_TEXT = 1 << 18;
  private static final int NOTHING = Integer.MIN_VALUE;

  private final Game game;
  private final Problems problems;
  private final ReplayFile file;
  private final Checkpoints points;
  private final ViewTrack track = new ViewTrack();
  private final OutboundSink sink;

  private LogFeed feed;

  /**
   * The number of entries of the open step that were applied.
   */
  private int fed;

  private int tick = NOTHING;
  private int target;

  /**
   * Whether nothing follows this tick before the next keyframe.
   */
  private boolean ends;
  private Future<Checkpoints.Jump> planned;
  private int plannedTick;
  private Checkpoints.Jump jump;

  /**
   * The number of chunks the last jump loaded.
   */
  private int jumped;
  private long jumpNanos;
  private int lastPoint;

  /**
   * The first tick that can be read.
   */
  private int first = Integer.MIN_VALUE;
  private final Set<Integer> badKeyframes = new HashSet<>();
  private boolean plannedFromFile;

  /**
   * Whether {@code restart} was asked for, and whether its state is on the way.
   */
  private boolean fresh, exact;
  boolean backwards;

  /**
   * Whether to avoid shortcuts over checkpoints.
   *
   * <p>An export needs this, as the checkpoints are not the same every time.
   */
  boolean onlyRun;

  /**
   * Whether the world is on the way to another place, which plays no sounds.
   */
  boolean seeking;

  /**
   * How long a tick lasts on the replay's clock.
   *
   * <p>This is longer in slow motion, so that shine and fades keep their speed.
   */
  long tickNanos = 50_000_000;
  private long clock = ReplayState.clockNanos;

  private final PlayerSnapshot before = new PlayerSnapshot(), now = new PlayerSnapshot();
  private ScreenState screen = new ScreenState();
  private byte[] window = {};
  private int heldKeys;

  /**
   * The presses, each as {@code {tick * 1000 + sub}}.
   */
  private final List<int[]> clicks = new ArrayList<>();

  /**
   * The blocks the client changed by itself.
   *
   * <p>The copy of the chunks only knows what the server sent.
   */
  private final Map<List<Integer>, Boolean> own = new LinkedHashMap<List<Integer>, Boolean>() {
    @Override
    protected boolean removeEldestEntry(Map.Entry<List<Integer>, Boolean> eldest) {
      return size() > 4096;
    }
  };

  /**
   * The measured times, used to choose between running and jumping.
   */
  private double tickMillis = 3, jumpMillis = 120;
  private int startFrom, startLength = 1;

  /**
   * How the last target was reached. Used by tests and logs.
   */
  private String way = "";
  private long planNanos, rollNanos;
  private int rolled;

  Stage(Game game, ReplayFile file, Checkpoints points, OutboundSink sink, Problems problems) {
    this.game = game;
    this.file = file;
    this.points = points;
    this.sink = sink;
    this.problems = problems;
  }

  ReplayFile file() {
    return file;
  }

  ViewTrack track() {
    return track;
  }

  PlayerSnapshot player() {
    return now;
  }

  /**
   * Whether the world is on the way to a stored state, where a picture would show it half-built.
   */
  boolean jumping() {
    return planned != null || jump != null || tick > target || tick == NOTHING;
  }

  boolean loaded() {
    return tick != NOTHING && jump == null;
  }

  int tick() {
    return tick;
  }

  /**
   * Whether the world is where the last target asked for, or as close as the file allows.
   */
  boolean arrived() {
    return loaded() && planned == null && (tick == target || tick < target && ends && nextKeyframe() > target);
  }

  /**
   * Returns the progress towards the target, from 0 to 1.
   */
  double progress() {
    if (arrived()) return 1;
    if (!loaded() || planned != null) return jump == null || jump.load.length == 0 ? 0 : 0.5 * jumped / jump.load.length;
    return Math.max(0, Math.min(0.99, 1 - (double) (target - tick) / startLength));
  }

  /**
   * Set where to go.
   *
   * <p>This is cheap to call every frame.
   */
  void target(int wanted) {
    int inside = Math.max(Math.max(first, file.info().startTick), Math.min(file.info().endTick - 1, wanted));
    if (inside == target && (planned != null || tick != NOTHING)) return;
    target = inside;
    // the copy of the chunks has already moved, so finish the jump and look again afterwards
    if (planned != null || jump != null) return;
    choose();
  }

  /**
   * Go to a place in the same way every time.
   *
   * <p>This starts from the last stored state in the file that leaves enough time for swings, particles and sounds to
   * begin. The preview takes the fastest way instead, which depends on what was seen before.
   */
  void restart(int wanted) {
    fresh = onlyRun = true;
    target = Math.max(Math.max(first, file.info().startTick), Math.min(file.info().endTick - 1, wanted));
    if (planned == null && jump == null) choose();
  }

  private boolean chooseFresh() {
    fresh = false;
    int key = file.keyframeAtOrBefore(target - EFFECTS);
    while (key >= 0 && badKeyframes.contains(key)) key = file.keyframeAtOrBefore(key - 1);
    if (key < 0) key = file.keyframeAtOrBefore(target);
    if (key < 0 || badKeyframes.contains(key)) return false;
    exact = true;
    plannedTick = key;
    plannedFromFile = true;
    planned = points.plan(key, true, tick == NOTHING);
    jumpNanos = System.nanoTime();
    return true;
  }

  /**
   * Choose between running on and jumping.
   *
   * <p>A jump is used if it is faster or the only way.
   */
  private void choose() {
    if (fresh && chooseFresh()) return;
    startFrom = tick;
    startLength = Math.max(1, target - tick);
    if (arrived()) return;
    boolean canRun = tick != NOTHING && tick <= target && !(ends && nextKeyframe() <= target);
    if (onlyRun && canRun) return;
    double best = canRun ? (target - tick) * tickMillis : Double.MAX_VALUE;
    int from = NOTHING;
    boolean fromFile = false;
    for (int back : new int[] {2, 0}) {
      int point = points.before(target - back), key = file.keyframeAtOrBefore(target - back);
      if (point >= 0 && usable(point) && cost(point) < best) {
        best = cost(point);
        from = point;
        fromFile = false;
      }
      if (key >= 0 && !badKeyframes.contains(key) && usable(key) && cost(key) < best) {
        best = cost(key);
        from = key;
        fromFile = true;
      }
      if (from != NOTHING || canRun) break;
    }
    if (from == NOTHING) {
      if (canRun) return;
      // the start is damaged, so use the first state that can be read
      for (int key : file.info().keyframes) if (!badKeyframes.contains(key) && from == NOTHING) from = key;
      if (from == NOTHING) throw new Unplayable();
      first = from;
      target = Math.max(target, from);
      fromFile = true;
    }
    plannedTick = from;
    plannedFromFile = fromFile;
    planned = points.plan(from, fromFile, tick == NOTHING);
    jumpNanos = System.nanoTime();
  }

  /**
   * Thrown when no keyframe of the file can be read.
   */
  static final class Unplayable extends RuntimeException {
    private static final long serialVersionUID = 1;
  }

  /**
   * Whether a jump is worth it.
   *
   * <p>Jumping to where the world already is, or behind it on the way, gains nothing.
   */
  private boolean usable(int from) {
    return tick == NOTHING || from > tick || tick > target;
  }

  private double cost(int from) {
    return jumpMillis + (target - from) * tickMillis;
  }

  private int nextKeyframe() {
    int[] all = file.info().keyframes;
    for (int key : all) if (key > tick && !badKeyframes.contains(key)) return key;
    return Integer.MAX_VALUE;
  }

  /**
   * Work towards the target until the deadline in {@code System.nanoTime}.
   *
   * <p>At least one step is always done.
   */
  void work(long deadline) {
    points.report();
    try {
      do {
        PlayScene.rolling = seeking || jump != null;
        if (planned != null) {
          if (!take(deadline)) return;
        } else if (jump != null) {
          load(deadline);
        } else if (tick < target && !(ends && nextKeyframe() > target)) {
          if (ends) choose();
          else step();
        } else {
          return;
        }
      } while (System.nanoTime() < deadline);
    } finally {
      PlayScene.rolling = false;
    }
  }

  /**
   * Wait for the plan until the deadline.
   */
  private boolean take(long deadline) {
    try {
      jump = planned.get(Math.max(0, deadline - System.nanoTime()), TimeUnit.NANOSECONDS);
      planned = null;
      jumped = -1;
      planNanos = System.nanoTime() - jumpNanos;
      return true;
    } catch (TimeoutException e) {
      return false;
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return false;
    } catch (ExecutionException e) {
      planned = null;
      problems.add(ReplayError.Code.FILE_DAMAGED, "The state at tick " + plannedTick + " cannot be loaded", e.getCause());
      if (plannedFromFile) badKeyframes.add(plannedTick);
      else points.remove(plannedTick);
      // the copy of the loaded chunks may be half changed
      tick = NOTHING;
      points.forget();
      choose();
      return true;
    }
  }

  private void load(long deadline) {
    WireAdapter wire = Adapters.wire;
    if (jumped < 0) {
      PlayScene.rolling = true;
      closeFeed();
      ReplayState.generation++;
      own.clear();
      if (jump.join) {
        if (Minecraft.getMinecraft().theWorld != null) game.leaveWorld();
        game.openConnection(file.info().player, sink);
        game.feed(jump.data.join, false);
        if (jump.data.respawn != null) game.feed(jump.data.respawn, false);
      } else {
        game.clearState();
      }
      for (int[] at : jump.unload) game.feed(wire.unloadPacket(at[0], at[1]), false);
      jumped = 0;
    }
    while (jumped < jump.load.length && System.nanoTime() < deadline) {
      int i = jumped++;
      if (jump.packets[i] == null) continue;
      game.feed(jump.packets[i], false);
      jump.packets[i] = null;
    }
    if (jumped < jump.load.length) return;
    for (int i = 0; i < jump.load.length; i++)
      for (int packed : jump.changed[i])
        game.relight(jump.load[i][0] << 4 | packed & 15, packed >>> 8, jump.load[i][1] << 4 | packed >>> 4 & 15);
    for (int[] at : jump.load) game.tiles(at[0], at[1]);
    game.restoreState(jump.state);
    now.copyFrom(jump.data.player);
    now.tick = jump.tick;
    before.copyFrom(now);
    screen = jump.data.screen;
    try {
      window(jump.data.window);
    } catch (IOException e) {
      problems.add(ReplayError.Code.FILE_DAMAGED, "The window size at tick " + jump.tick, e);
    }
    heldKeys = jump.data.heldKeys;
    HudValues.clearReplay();
    for (StateData.HudValue v : jump.data.hud) HudValues.replay(v.id, v.text, v.age);
    clicks.clear();
    int[] presses = jump.data.clicks;
    for (int i = 0; i + 1 < presses.length; i += 2) clicks.add(new int[] {jump.tick - presses[i], 500, presses[i + 1]});
    for (int[] block : jump.data.predicted) own.put(Arrays.asList(block[0], block[1], block[2]), true);
    tick = jump.tick;
    if (exact) PlayHooks.evenClock();
    exact = false;
    press();
    lastPoint = tick;
    ends = false;
    fed = 0;
    try {
      feed = new LogFeed(file, tick, now, jump.data.view, track);
    } catch (IOException e) {
      problems.add(ReplayError.Code.FILE_DAMAGED, "The log after tick " + tick, e);
      feed = null;
      ends = true;
    }
    way = String.format(java.util.Locale.ROOT, "%s %d%s, plan %.0f ms, %d chunks %.0f ms", plannedFromFile ? "keyframe" : "checkpoint", tick,
        jump.join ? " joined" : "", planNanos / 1e6, jump.load.length, (System.nanoTime() - jumpNanos - planNanos) / 1e6);
    rolled = 0;
    rollNanos = 0;
    jump = null;
    jumpMillis = jumpMillis * 0.7 + (System.nanoTime() - jumpNanos) / 1e6 * 0.3;
    choose();
  }

  private LogFeed.Step open() {
    if (feed == null) return null;
    try {
      LogFeed.Step step = feed.next();
      ends = step.last;
      if (ends && feed.broken()) problems.add(ReplayError.Code.FILE_DAMAGED, "A part of the recording is missing after tick " + tick, null);
      return step;
    } catch (IOException e) {
      problems.add(ReplayError.Code.FILE_DAMAGED, "The log after tick " + tick, e);
      closeFeed();
      ends = true;
      return null;
    }
  }

  private void closeFeed() {
    try {
      if (feed != null) feed.close();
    } catch (IOException e) {
      problems.add(ReplayError.Code.IO, "Closing the log", e);
    }
    feed = null;
  }

  /**
   * Apply what arrived up to this part of the way to the next tick.
   */
  void feed(double partial) {
    LogFeed.Step step = open();
    if (step == null) return;
    int until = (int) (partial * 1000);
    List<byte[]> packets = new ArrayList<>();
    while (fed < step.before && step.entries.get(fed).sub <= until) apply(step, step.entries.get(fed++), packets);
    points.applied(packets);
  }

  private void step() {
    LogFeed.Step step = open();
    if (step == null || step.last) {
      feed(1);
      ends = true;
      return;
    }
    long start = System.nanoTime();
    List<byte[]> packets = new ArrayList<>();
    while (fed < Math.max(step.before, step.early)) apply(step, step.entries.get(fed++), packets);
    before.copyFrom(now);
    now.copyFrom(step.player);
    for (int i = 0; i < step.slots.length; i++) game.applySlot(step.slots[i], step.items[i]);
    clock += tickNanos;
    time(clock);
    game.seed(mix(file.info().createdMillis, step.tick));
    HudValues.replayTick();
    PlayHooks.near = target - step.tick <= EFFECTS;
    PlayHooks.moment = step.tick;
    try {
      game.prePlayer(before, now);
      game.runTick();
      game.postPlayer(before, now);
    } finally {
      PlayHooks.moment = Double.NaN;
    }
    tick = step.tick;
    // how much the tick used of the last one is not always the same
    game.seed(mix(file.info().createdMillis, ~step.tick));
    while (fed < step.entries.size()) apply(step, step.entries.get(fed++), packets);
    points.applied(packets);
    feed.pass();
    fed = 0;
    checkpoint();
    rolled++;
    rollNanos += System.nanoTime() - start;
    tickMillis = tickMillis * 0.95 + (System.nanoTime() - start) / 1e6 * 0.05;
  }

  private static void time(long nanos) {
    if (nanos > ReplayState.clockNanos) ReplayState.clockNanos = nanos;
  }

  /**
   * Set the replay's clock to this part of the way to the next tick.
   */
  void clock(double partial) {
    HudValues.partial(partial);
    time(clock + (long) (tickNanos * partial));
  }

  /**
   * Return to the preview, which uses its own clock.
   */
  void exported() {
    onlyRun = false;
    clock = ReplayState.clockNanos;
  }

  /**
   * Restore the presses before a jump.
   *
   * <p>The clock never goes back, so they are shown a second into its future.
   */
  private void press() {
    clock = ReplayState.clockNanos;
    for (int[] click : clicks) {
      if (click[0] < tick - CLICKS) continue;
      time(clock + (long) ((click[0] - tick + CLICKS + click[1] / 1000.0) * 50_000_000));
      HudValues.pressAge = tick - click[0];
      game.keys(heldKeys, click[2]);
    }
    HudValues.pressAge = 0;
    clock += CLICKS * 50_000_000L + 50_000_000L;
    time(clock);
    game.keys(heldKeys, 0);
  }

  private static long mix(long a, long b) {
    long z = a + b * 0x9E3779B97F4A7C15L;
    z = (z ^ z >>> 30) * 0xBF58476D1CE4E5B9L;
    z = (z ^ z >>> 27) * 0x94D049BB133111EBL;
    return z ^ z >>> 31;
  }

  private void checkpoint() {
    if (Adapters.capture == null || ReplayState.exporting) return;
    int every = backwards && target - tick < FAR ? NEAR : FAR;
    int newest = points.before(tick);
    if (tick - newest < every && newest >= 0 || tick - lastPoint < every) return;
    lastPoint = tick;
    try {
      Checkpoints.Extra extra = new Checkpoints.Extra();
      extra.player.copyFrom(now);
      track.at(tick, extra.view);
      extra.screen = screen;
      extra.window = window;
      extra.heldKeys = heldKeys;
      extra.clicks = new int[clicks.size() * 2];
      for (int i = 0; i < clicks.size(); i++) {
        extra.clicks[i * 2] = tick - clicks.get(i)[0];
        extra.clicks[i * 2 + 1] = clicks.get(i)[2];
      }
      for (int id = 0; id < HudValues.COUNT; id++)
        if (HudValues.replayed(id) != null) extra.hud.add(new StateData.HudValue(id, HudValues.age(id), HudValues.replayed(id)));
      WorldState state = PlayHooks.inScene(Adapters.capture::captureState);
      state.tick = tick;
      state.predicted.clear();
      for (List<Integer> at : own.keySet())
        state.predicted.add(new int[] {at.get(0), at.get(1), at.get(2), game.blockState(at.get(0), at.get(1), at.get(2))});
      points.add(tick, state, extra, target);
    } catch (RuntimeException | LinkageError e) {
      problems.add(ReplayError.Code.INTERNAL, "Checkpoint", e);
    }
  }

  private void apply(LogFeed.Step step, LogFeed.Entry entry, List<byte[]> packets) {
    PlayHooks.near = target - step.tick <= EFFECTS;
    PlayHooks.moment = entry.inTick || entry.sub < 0 ? step.tick : step.tick - 1 + entry.sub / 1000.0;
    try {
      if (entry.type == LogType.PACKET) {
        packets.add(entry.data);
        game.feed(entry.data, entry.inTick);
      } else {
        local(entry);
      }
    } catch (IOException | RuntimeException | LinkageError e) {
      problems.add(ReplayError.Code.FILE_DAMAGED, "A log entry of type " + entry.type, e);
    } finally {
      PlayHooks.moment = Double.NaN;
    }
  }

  private void local(LogFeed.Entry entry) throws IOException {
    ByteReader in = new ByteReader(entry.data, 0, entry.data.length);
    boolean near = !PlayScene.rolling || PlayHooks.near;
    // an export also needs what began shortly before its clip
    boolean heard = !PlayScene.rolling || PlayHooks.near && ReplayState.exporting;
    switch (entry.type) {
      case LogType.SCREEN:
        screen = opened(screen, in.u8());
        if (screen.kind == ScreenState.NONE) game.closeScreen();
        else game.openScreen(screen.kind, screen);
        break;
      case LogType.SCREEN_STATE:
        ScreenState next = new ScreenState();
        EntryCodec.readScreen(in, next);
        screen = next;
        game.screenState(screen);
        break;
      case LogType.KEYS:
        heldKeys = in.u16();
        int pressed = in.u8();
        if (pressed != 0) {
          clicks.add(new int[] {tick, Math.max(0, entry.sub), pressed});
          while (clicks.get(0)[0] < tick - CLICKS) clicks.remove(0);
        }
        game.keys(heldKeys, pressed);
        break;
      case LogType.SOUND:
        int kind = in.u8();
        in.varint();
        String name = in.string(1024);
        if (heard && kind < 2 && Adapters.sound != null)
          Adapters.sound.play(name, in.f32(), in.f32(), in.f32(), in.f32(), in.f32(), kind == 1);
        break;
      case LogType.EFFECT:
        if (near) game.effect(in.svarint(), in.svarint(), in.svarint(), in.svarint(), in.svarint());
        break;
      case LogType.HIT:
        if (near) game.hitParticle(in.svarint(), in.svarint(), in.svarint(), in.svarint());
        break;
      case LogType.CRACK:
        game.crack(in.svarint(), in.svarint(), in.svarint(), in.svarint());
        break;
      case LogType.BLOCK:
        int x = in.svarint(), y = in.svarint(), z = in.svarint(), state = in.svarint();
        own.put(Arrays.asList(x, y, z), true);
        game.setBlock(x, y, z, state, in.svarint());
        break;
      case LogType.CHAT:
        int id = in.svarint();
        game.chatLine(id, in.string(MAX_TEXT), 0);
        break;
      case LogType.ACTIONBAR:
        boolean rainbow = (in.u8() & 1) != 0;
        game.actionBar(in.string(MAX_TEXT), rainbow);
        break;
      case LogType.WINDOW:
        window(entry.data);
        break;
      case LogType.HUD:
        int value = in.varint();
        HudValues.replay(value, in.u8() == 0 ? null : in.string(MAX_TEXT), 0);
        break;
      case LogType.VOICE:
        if (heard && PlayHooks.voice != null) PlayHooks.voice.accept(entry.data);
        break;
      default:
        // SEED, MARK, TAKE and PACK need nothing while playing
    }
  }

  private void window(byte[] data) throws IOException {
    if (data.length == 0) return;
    ByteReader in = new ByteReader(data, 0, data.length);
    PlayScene.windowWidth = Math.max(1, in.varint());
    PlayScene.windowHeight = Math.max(1, in.varint());
    PlayScene.guiScale = in.varint();
    PlayScene.fovSetting = in.f32();
    PlayScene.viewBob = in.u8() != 0;
    window = data;
  }

  /**
   * Returns a state of another kind which keeps everything else that is switched on.
   *
   * <p>A new object is needed because the old one may be on its way into a checkpoint.
   */
  private static ScreenState opened(ScreenState old, int kind) {
    ScreenState next = new ScreenState();
    next.kind = kind;
    next.debug = old.debug;
    next.hudHidden = old.hudHidden;
    next.tabList = old.tabList;
    next.sapphireHudHidden = old.sapphireHudHidden;
    return next;
  }

  @Override
  public String toString() {
    return way + ", " + rolled + " ticks " + rollNanos / 1_000_000 + " ms";
  }

  int heldKeys() {
    return heldKeys;
  }

  /**
   * Returns the presses of the last second as {@code {tick, sub, key}}, for click counters after a jump.
   */
  List<int[]> clicks() {
    return clicks;
  }

  boolean pointerShown() {
    return screen.kind != ScreenState.NONE;
  }

  void close() {
    planned = null;
    jump = null;
    closeFeed();
    points.close();
    HudValues.clearReplay();
    tick = NOTHING;
  }
}
