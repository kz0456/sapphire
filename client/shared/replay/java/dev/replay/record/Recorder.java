package dev.replay.record;

import dev.replay.adapter.CaptureAdapter;
import dev.replay.adapter.ColumnData;
import dev.replay.adapter.PacketKind;
import dev.replay.adapter.PlayerSnapshot;
import dev.replay.adapter.ScreenState;
import dev.replay.adapter.WireAdapter;
import dev.replay.api.ClipOffer;
import dev.replay.api.EngineSettings;
import dev.replay.api.Highlight;
import dev.replay.api.HighlightKind;
import dev.replay.api.Highlights;
import dev.replay.api.LibraryItem;
import dev.replay.api.OfferEnd;
import dev.replay.api.RecorderStatus;
import dev.replay.api.RecorderStatus.State;
import dev.replay.api.RecordingControl;
import dev.replay.api.ReplayError;
import dev.replay.engine.EngineContext;
import dev.replay.engine.EngineImpl;
import dev.replay.format.ByteWriter;
import dev.replay.format.EntryCodec;
import dev.replay.format.FileInfo;
import dev.replay.format.LogType;
import dev.replay.format.PacketReader;
import dev.replay.format.StateData;
import dev.replay.format.Storage;
import dev.replay.library.LibraryIntake;
import dev.replay.render.PictureGrabber;
import dev.sapphire.replay.HudValues;
import dev.sapphire.replay.ReplayState;
import io.netty.channel.Channel;
import java.io.File;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.item.EntityXPOrb;

/**
 * Records what happens on the client thread tick by tick and hands it to the worker.
 *
 * <p>Exists while the module is switched on. The worker and the tap only exist while connected.
 */
final class Recorder implements RecordingControl, Highlights {
  private static final int SEND_EVERY = 20;
  private static final int KEYFRAME = 600, KEYFRAME_MOST = 2400;
  private static final long SLOW_STATE = 2_000_000;

  /**
   * The nanoseconds per tick spent on reading columns.
   */
  private static final long GATHER = 3_000_000;
  private static final int PICTURE_EVERY = 100, PICTURE_WIDTH = 240, PICTURE_HEIGHT = 135;

  private static final long TICK = 50_000_000;

  /**
   * The number of ticks kept for click counters.
   */
  private static final int CLICKS = 20;

  /**
   * The colors by kind.
   */
  private static final int[] COLOURS = {0xFFFFAA00, 0xFFFF5555, 0xFFFF55FF, 0xFF55FFFF, 0xFFFFFFFF};
  private static final int BED = 26, BROKEN = 2001, STATUS = 0x1A, VELOCITY = 0x12;

  private final EngineContext context;
  private final CaptureAdapter capture;
  private final WireAdapter wire;
  private final FileThread files = new FileThread();
  private final ClipSaver clips;
  private final HighlightRules rules;
  private final Offers offers;
  final ViewLog views;

  /**
   * The tap of a connection that was just made.
   */
  private volatile Tap next;
  private Tap tap;
  private Worker worker;
  private LogBuffer buffer;

  /**
   * Whether the log is needed, rather than only the chunks.
   */
  private boolean logging;
  private boolean keyframeWanted, positionWanted;

  /**
   * The columns a recorder that started late still has to read, or null if there are none.
   */
  private ArrayDeque<int[]> missing;
  private Microphone microphone;

  /**
   * When the last tick of this game loop was due.
   */
  private long moment;
  private int nextPicture;
  private int keyframeEvery = KEYFRAME, slow, lastKeyframe, lastSent;

  /**
   * The current tick.
   *
   * <p>This never goes back, not even between connections.
   */
  private int tick;
  private boolean inTick;

  /**
   * The ticks of this game loop, and the place in the current tick.
   */
  private int ran, due, sub;
  private float partial;

  private final ByteWriter entry = new ByteWriter(1024), slots = new ByteWriter(1024);
  private PlayerSnapshot player = new PlayerSnapshot(), before = new PlayerSnapshot();
  private boolean wholePlayer;
  private ScreenState screen = new ScreenState(), shown = new ScreenState();
  private byte[] screenBytes = {}, windowBytes = {};
  private int heldKeys, slotCount;

  private final String[] hud = new String[HudValues.COUNT];
  private final int[] hudAt = new int[HudValues.COUNT];

  /**
   * The presses, each as {@code {tick, key}}.
   */
  private final List<int[]> clicks = new ArrayList<>();

  private FileInfo known, fileInfo;
  private TakeFile file;
  private boolean paused;
  private int recorded;
  private ReplayError problem, warning;
  private boolean closing;
  private RecorderStatus told = RecorderStatus.off();

  Recorder(EngineContext context, CaptureAdapter capture, WireAdapter wire) {
    this.context = context;
    this.capture = capture;
    this.wire = wire;
    clips = new ClipSaver(context, files);
    views = new ViewLog(this);
    rules = new HighlightRules((kind, count) -> highlight(kind, "", count),
        (x, y, z) -> game().blockId(x, y, z) != BED);
    offers = new Offers(context, clips::save);
  }

  private Storage storage() {
    return context.find(Storage.class);
  }

  Worker worker() {
    return worker;
  }

  int tick() {
    return tick;
  }

  boolean logging() {
    return logging;
  }

  CaptureAdapter capture() {
    return capture;
  }

  EngineSettings settings() {
    return context.settings();
  }

  /**
   * Invoked on the network thread when the login succeeded.
   */
  void connected(Channel channel) {
    connect(channel, false);
  }

  private void connect(Channel channel, boolean late) {
    Tap made = new Tap(capture, channel, late);
    made.attach();
    next = made;
  }

  /**
   * Start recording in the middle of a game.
   *
   * <p>The tap begins with the first packet it has seen itself.
   */
  private void late() {
    boolean forbidden = context.recordingForbidden();
    if (problem != null && problem.code == ReplayError.Code.FORBIDDEN && !forbidden) problem = null;
    if (next != null || problem != null || ReplayState.active || game().playerId() < 0) return;
    Channel channel = game().channel();
    if (forbidden) forbidden();
    else if (channel != null && channel.isOpen()) connect(channel, true);
  }

  private GameInfo game() {
    return (GameInfo) capture;
  }

  /**
   * Invoked when the game applies a packet.
   */
  void applied(Object packet) {
    Tap coming = next;
    if (coming != null && coming.holds(packet)) {
      ended();
      next = null;
      begin(coming);
    }
    if (tap == null) return;
    byte[] bytes = tap.take(packet, this::passed);
    if (bytes != null) packet(bytes);
    if (tap != null && tap.problem() != null) broken(tap.problem());
  }

  private void begin(Tap made) {
    tap = made;
    worker = new Worker(capture, wire, storage());
    buffer = worker.take();
    positionWanted = true;
    limits();
    EngineSettings s = settings();
    TakeFile open = file;
    boolean ring = s.instantReplay;
    call(() -> {
      worker.toRing = ring;
      worker.file = open;
    });
    logging = ring || open != null;
    if (logging) askHud(true);
    if (!made.late) return;
    try {
      game().missed(this::packet);
    } catch (IOException | RuntimeException e) {
      broken(e);
      return;
    }
    missing = new ArrayDeque<>(game().columns());
  }

  /**
   * Read columns for a few milliseconds.
   *
   * <p>Packets are still applied to the columns that were already read.
   */
  private void gather() {
    long start = System.nanoTime();
    Worker to = worker;
    while (System.nanoTime() - start < GATHER) {
      int[] at = missing.poll();
      if (at == null) {
        missing = null;
        positionWanted = false;
        keyframeWanted = true;
        break;
      }
      ColumnData column = game().column(at[0], at[1]);
      if (column != null) call(() -> to.column(at[0], at[1], column.mask, column.raw));
      if (tap == null) return;
    }
    send();
  }

  private void limits() {
    EngineSettings s = settings();
    worker.ring.limits(Math.max(2400, s.bufferTicks), (long) s.bufferMegabytes << 20);
  }

  /**
   * Invoked when the recorder itself failed. The game goes on without it.
   */
  void broken(Throwable why) {
    EngineImpl.LOG.error("Recording stopped on this server", why);
    problem = ReplayError.of(ReplayError.Code.INTERNAL, why);
    finish();
    ended();
  }

  /**
   * Invoked when the connection is over or no longer recorded.
   */
  void ended() {
    if (tap == null) return;
    offers.close(OfferEnd.CANCELLED);
    rules.clear();
    clips.tick(tick, true, this);
    if (file != null) {
      TakeFile open = file;
      if (settings().keepRecordingAcrossServers && settings().enabled) call(() -> {
        worker.flush();
        open.interrupted();
      });
      else finish();
    }
    if (closing) call(() -> files.close(0));
    listen(false);
    // do not create a new one, not even when the worker is behind
    if (!buffer.isEmpty()) worker.give(buffer);
    worker.end();
    tap.detach();
    tap = null;
    worker = null;
    buffer = null;
    logging = keyframeWanted = positionWanted = false;
    missing = null;
    askHud(false);
    OwnBlocks.clear();
    clicks.clear();
    views.clear();
    known = null;
    if (!closing) tell();
  }

  /**
   * Invoked for a packet that never came to the client thread, either because the network thread handled it or
   * something dropped it.
   */
  private void passed(byte[] bytes) {
    int id = id(bytes);
    if (wire.kind(id) == PacketKind.NETTY_ONLY && wire.playable(id)) packet(bytes);
  }

  private static int id(byte[] packet) {
    try {
      return new PacketReader(packet, 0, packet.length).varint();
    } catch (IOException e) {
      return -1;
    }
  }

  private void packet(byte[] bytes) {
    if (buffer == null) return;
    int id = id(bytes);
    if (id == STATUS) status(bytes);
    PacketKind kind = wire.kind(id);
    if (kind == PacketKind.JOIN) positionWanted = true;
    if (kind == PacketKind.JOIN || kind == PacketKind.RESPAWN) OwnBlocks.clear();
    if (kind == PacketKind.POSITION && positionWanted && missing == null) {
      positionWanted = false;
      keyframeWanted = true;
    }
    if (kind == PacketKind.SPAWN) spawned = wire.spawnedEntity(bytes, 0, bytes.length);
    buffer.packet(sub(), inTick, bytes);
    full();
  }

  private void full() {
    if (buffer.full()) send();
  }

  private void send() {
    if (buffer == null || buffer.isEmpty()) return;
    lastSent = tick;
    worker.give(buffer);
    buffer = worker.take();
    if (buffer != null) return;
    // for what still has to be written at the end
    buffer = new LogBuffer();
    broken(new IllegalStateException("The recorder cannot keep up"));
  }

  void call(Runnable work) {
    // it failed a moment ago in the middle of something
    if (buffer == null) return;
    buffer.call(work);
    full();
  }

  /**
   * Returns an empty payload to fill.
   *
   * <p>This has to be followed by {@code write(type)}.
   */
  ByteWriter entry() {
    return entry.reset();
  }

  void write(int type) {
    if (buffer == null) return;
    buffer.entry(type, entry);
    full();
  }

  void write(int type, ByteWriter payload) {
    if (buffer == null) return;
    buffer.entry(type, payload);
    full();
  }

  /**
   * Whether the worker is behind, in which case a camera sample can be skipped.
   */
  boolean busy() {
    return worker.behind();
  }

  /**
   * Returns the place in the current tick, from 0 to 999.
   *
   * <p>This never goes back within a tick.
   */
  int sub() {
    if (!inTick) sub = Math.max(sub, due > ran ? 999 : Math.max(0, Math.min(999, (int) (partial * 1000))));
    return sub;
  }

  /**
   * Whether the log accepts what happens now.
   */
  boolean writes() {
    return logging && tap != null && !positionWanted;
  }

  /**
   * Invoked once per game loop, before its ticks.
   */
  void timer(int ticks, float partialTicks) {
    ran = 0;
    due = ticks;
    partial = partialTicks;
    if (microphone != null) moment = System.nanoTime() - (long) (partialTicks * TICK);
  }

  void tickStart() {
    inTick = true;
    sub();
  }

  void tickEnd() {
    inTick = false;
    ran++;
    if (tap == null) {
      late();
      return;
    }
    if (context.recordingForbidden()) {
      forbidden();
      return;
    }
    if (worker.problem() != null) {
      broken(worker.problem());
      return;
    }
    PlayerSnapshot now = before;
    if (!capture.player(now)) return;
    if (logging) tick(now);
    else tick++;
    sub = 0;
    if (tap != null && missing != null) gather();
    if (tap == null) return;
    listen(settings().microphone && logging && (settings().instantReplay || !paused));
    if (logging && (keyframeWanted || tick - lastKeyframe >= keyframeEvery && !positionWanted)) keyframe();
    if (logging && !positionWanted) {
      rules.tick(tick);
      if (tick >= nextPicture && settings().clipThumbnails) picture();
    }
    offers.tick(tick);
    clips.tick(tick, false, this);
    watchFile();
    if (tap != null && tick - lastSent >= SEND_EVERY) send();
    tell();
  }

  private void tick(PlayerSnapshot now) {
    views.endOfTick();
    screen();
    keys();
    window();
    hud();
    tick++;
    slots.reset();
    slotCount = 0;
    capture.slots(wholePlayer, (slot, item) -> {
      slotCount++;
      EntryCodec.writeSlot(slots, slot, item);
    });
    ByteWriter out = entry().svarint(1);
    EntryCodec.writePlayer(out, wholePlayer ? null : player, now);
    out.varint(slotCount).bytes(slots.data, 0, slots.size);
    if (microphone != null) buffer.time(moment - Math.max(0, due - ran) * TICK);
    write(LogType.TICK);
    now.tick = tick;
    before = player;
    player = now;
    wholePlayer = false;
    if (file != null && !paused) recorded++;
  }

  /**
   * Open or close the microphone.
   */
  private void listen(boolean wanted) {
    if (wanted == (microphone != null)) return;
    if (!wanted) microphone.close();
    microphone = wanted ? new Microphone() : null;
    moment = System.nanoTime();
    Microphone now = microphone;
    Worker to = worker;
    call(() -> to.listen(now));
  }

  /**
   * Ask the HUD to report what it shows, which it only does while it is recorded.
   */
  private void askHud(boolean wanted) {
    HudValues.recording(wanted);
    Arrays.fill(hud, null);
  }

  private void hud() {
    for (int id = 0; id < hud.length; id++) {
      String now = HudValues.shown(id);
      // this is the same object as long as nothing changed
      if (now == hud[id]) continue;
      hud[id] = now;
      // this belongs to the tick that is about to end
      hudAt[id] = tick + 1;
      entry().varint(id).u8(now == null ? 0 : 1);
      if (now != null) entry.string(now);
      write(LogType.HUD);
    }
  }

  private void screen() {
    ScreenState now = screen;
    now.creativeScroll = 0;
    capture.screen(now);
    ByteWriter out = entry();
    EntryCodec.writeScreen(out, now);
    if (out.size == screenBytes.length && same(out, screenBytes)) return;
    screenBytes = out.toByteArray();
    if (now.kind != shown.kind || !now.type.equals(shown.type)) {
      write(LogType.SCREEN, new ByteWriter(64).u8(now.kind).string(now.type));
    }
    write(LogType.SCREEN_STATE, new ByteWriter(screenBytes.length).bytes(screenBytes, 0, screenBytes.length));
    screen = shown;
    shown = now;
  }

  private static boolean same(ByteWriter a, byte[] b) {
    for (int i = 0; i < b.length; i++) if (a.data[i] != b[i]) return false;
    return true;
  }

  private void keys() {
    int held = capture.heldKeys();
    if (held == heldKeys) return;
    heldKeys = held;
    entry().u16(sub).u16(held).u8(0);
    write(LogType.KEYS);
  }

  /**
   * Record that a key went down.
   *
   * @param key One of {@code Keys.PRESSED_*}.
   */
  void press(int key) {
    if (!writes()) return;
    heldKeys = capture.heldKeys();
    entry().u16(sub()).u16(heldKeys).u8(key);
    write(LogType.KEYS);
    clicks.add(new int[] {tick, key});
    if (clicks.size() > 1000 || clicks.get(0)[0] < tick - CLICKS) clicks.removeIf(click -> click[0] < tick - CLICKS);
  }

  /**
   * Whether a packet is being applied.
   *
   * <p>Everything the game does during this happens again when the packet is played.
   */
  boolean applying;

  /**
   * The entity spawned by the packet that is being applied, or -1.
   */
  private int spawned = -1;
  private int[] crack = {};

  /**
   * The number of chat lines so far, and the ID of the last one.
   */
  private int lines, line;
  private static final int OWN_LINE = 0x40000000;

  void sound(boolean world, String name, double x, double y, double z, float volume, float pitch) {
    if (!writes()) return;
    entry().u8(world ? 0 : 1).varint(0).string(name).f32((float) x).f32((float) y).f32((float) z).f32(volume).f32(pitch);
    write(LogType.SOUND);
  }

  void effect(int type, int x, int y, int z, int data) {
    if (applying || !writes()) return;
    if (type == BROKEN && (data & 4095) == BED) rules.bed(x, y, z, tick);
    entry().svarint(type).svarint(x).svarint(y).svarint(z).svarint(data);
    write(LogType.EFFECT);
  }

  void hit(int x, int y, int z, int face) {
    if (!writes()) return;
    entry().svarint(x).svarint(y).svarint(z).svarint(face);
    write(LogType.HIT);
  }

  void crack(int x, int y, int z, int stage) {
    if (applying || !writes()) return;
    int[] now = {x, y, z, stage};
    if (Arrays.equals(now, crack)) return;
    crack = now;
    entry().svarint(x).svarint(y).svarint(z).svarint(stage);
    write(LogType.CRACK);
  }

  void block(int x, int y, int z, int state, int flags) {
    if (applying || tap == null) return;
    OwnBlocks.add(x, y, z);
    if (!writes()) return;
    entry().svarint(x).svarint(y).svarint(z).svarint(state).svarint(flags);
    write(LogType.BLOCK);
  }

  /**
   * Record a chat line.
   *
   * @param again Whether the line replaces the last one, with a count behind it.
   */
  void chat(int id, String json, boolean again) {
    if (!writes()) return;
    if (id == 0) id = again && line != 0 ? line : OWN_LINE + ++lines;
    line = id;
    entry().svarint(id).string(json);
    write(LogType.CHAT);
  }

  void actionBar(String text, boolean rainbow) {
    if (!writes()) return;
    entry().u8(rainbow ? 1 : 0).string(text == null ? "" : text);
    write(LogType.ACTIONBAR);
  }

  /**
   * Record what the client does by itself, in the form of the packet that would cause it.
   */
  void asPacket(int... bytes) {
    if (applying || tap == null || positionWanted) return;
    ByteWriter packet = entry();
    for (int b : bytes) packet.u8(b);
    packet(packet.toByteArray());
  }

  /**
   * Record the velocity of a spawned entity.
   *
   * <p>Orbs, and items on some servers, arrive without one and the client makes one up.
   */
  void spawned() {
    int id = spawned;
    spawned = -1;
    if (id == -1 || Minecraft.getMinecraft().theWorld == null) return;
    Entity e = Minecraft.getMinecraft().theWorld.getEntityByID(id);
    if (!(e instanceof EntityItem) && !(e instanceof EntityXPOrb)) return;
    ByteWriter packet = entry().u8(VELOCITY);
    if (wire.protocol() < 47) packet.u8(id >>> 24).u8(id >>> 16).u8(id >>> 8).u8(id);
    else packet.varint(id);
    for (double motion : new double[] {e.motionX, e.motionY, e.motionZ}) {
      int speed = (int) Math.round(Math.max(-3.9, Math.min(3.9, motion)) * 8000);
      packet.u8(speed >> 8).u8(speed);
    }
    packet(packet.toByteArray());
  }

  private void window() {
    FileInfo now = new FileInfo();
    game().window(now);
    ByteWriter out = entry().varint(now.width).varint(now.height).varint(now.guiScale).f32(now.fovSetting)
        .u8(now.viewBob ? 1 : 0).varint(now.renderDistance);
    if (out.size == windowBytes.length && same(out, windowBytes)) return;
    windowBytes = out.toByteArray();
    write(LogType.WINDOW);
  }

  /**
   * Take a small picture of the game for the library.
   *
   * <p>This is done every few seconds, but never while a menu is open.
   */
  private void picture() {
    PictureGrabber grabber = context.find(PictureGrabber.class);
    if (grabber == null || worker.behind()) return;
    if (net.minecraft.client.Minecraft.getMinecraft().currentScreen != null) {
      // the last frame still shows the menu when it closes
      nextPicture = tick + 10;
      return;
    }
    int at = tick;
    Worker to = worker;
    boolean started = grabber.grab(PICTURE_WIDTH, PICTURE_HEIGHT, pixels -> {
      if (worker == to && writes()) call(() -> to.picture(at, PICTURE_WIDTH, PICTURE_HEIGHT, pixels));
    });
    nextPicture = tick + (started ? PICTURE_EVERY : 5);
  }

  private void keyframe() {
    long start = System.nanoTime();
    Worker.Moment moment = new Worker.Moment();
    try {
      moment.state = capture.captureState();
    } catch (RuntimeException | LinkageError e) {
      broken(e);
      return;
    }
    long took = System.nanoTime() - start;
    // one slow time can be anything. twice in a row it is the world, until it is fast again
    if (!keyframeWanted) {
      slow = took > SLOW_STATE ? slow + 1 : 0;
      if (slow == 0) keyframeEvery = Math.max(KEYFRAME, keyframeEvery / 2);
      else if (slow > 1 && keyframeEvery < KEYFRAME_MOST) {
        slow = 0;
        keyframeEvery *= 2;
        EngineImpl.LOG.info("Reading the world took {} ms: every {} s from now on", took / 1_000_000.0, keyframeEvery / 20);
      }
    }
    keyframeWanted = false;
    lastKeyframe = tick;
    moment.tick = moment.state.tick = tick;
    moment.view = views.last();
    moment.window = windowBytes;
    clicks.removeIf(click -> click[0] < tick - CLICKS);
    moment.clicks = new int[clicks.size() * 2];
    for (int i = 0; i < clicks.size(); i++) {
      moment.clicks[i * 2] = tick - clicks.get(i)[0];
      moment.clicks[i * 2 + 1] = clicks.get(i)[1];
    }
    moment.hud = new ArrayList<>();
    for (int id = 0; id < hud.length; id++)
      if (hud[id] != null) moment.hud.add(new StateData.HudValue(id, tick - hudAt[id], hud[id]));
    if (known == null) describe();
    Worker to = worker;
    call(() -> to.keyframe(moment));
    // from here on, the log can be read without what was before
    wholePlayer = true;
    views.whole();
    if (shown.kind != ScreenState.NONE) write(LogType.SCREEN, new ByteWriter(64).u8(shown.kind).string(shown.type));
    write(LogType.WINDOW, new ByteWriter(windowBytes.length).bytes(windowBytes, 0, windowBytes.length));
  }

  FileInfo describe() {
    FileInfo info = new FileInfo();
    info.protocol = wire.protocol();
    info.gameVersion = wire.gameVersion();
    info.createdMillis = System.currentTimeMillis();
    game().describe(info);
    if (info.player.uuid == null && known != null) {
      // the world is already gone
      info.player = known.player;
      info.entityId = known.entityId;
      info.server = known.server;
    }
    game().window(info);
    known = info;
    return info;
  }

  void changed(EngineSettings was, EngineSettings now) {
    if (tap == null) return;
    limits();
    if (!now.microphone) listen(false);
    if (was.instantReplay == now.instantReplay) return;
    Worker to = worker;
    if (now.instantReplay) {
      call(() -> to.toRing = true);
      logging = true;
      keyframeWanted = !positionWanted;
      startLog();
    } else {
      offers.close(OfferEnd.CANCELLED);
      clips.tick(tick, true, this);
      call(() -> {
        to.flush();
        to.toRing = false;
        to.ring.clear();
      });
      quiet();
    }
    tell();
  }

  private void startLog() {
    askHud(true);
    wholePlayer = true;
    views.clear();
    screenBytes = new byte[0];
    windowBytes = new byte[0];
    shown = new ScreenState();
  }

  /**
   * Stop the log if nobody needs it.
   */
  private void quiet() {
    if (tap == null || settings().instantReplay || file != null) return;
    logging = false;
    askHud(false);
    Worker to = worker;
    call(to::idle);
  }

  private void forbidden() {
    if (problem != null && problem.code == ReplayError.Code.FORBIDDEN) return;
    problem = ReplayError.of(ReplayError.Code.FORBIDDEN);
    finish();
    ended();
    tell();
  }

  private ReplayError notNow() {
    if (problem != null && problem.code == ReplayError.Code.FORBIDDEN) return problem;
    // recording was just switched on. the tap follows in a moment, and what waits for it begins then
    boolean soon = tap == null ? problem == null && !ReplayState.active && game().playerId() >= 0 : missing != null;
    return soon || tap != null && !positionWanted ? null : ReplayError.of(ReplayError.Code.NOT_IN_WORLD);
  }

  @Override
  public ReplayError start() {
    ReplayError no = notNow();
    if (no != null) return no;
    if (file != null) return ReplayError.of(ReplayError.Code.ALREADY_RECORDING);
    LibraryIntake library = context.find(LibraryIntake.class);
    long free = usable(context.folder());
    if (free < Disk.START) return new ReplayError(ReplayError.Code.DISK_FULL, "", free);
    problem = warning = null;
    file = new TakeFile(files, storage(), () -> library.newFile(LibraryItem.Kind.RECORDING), describe());
    fileInfo = describe();
    paused = false;
    recorded = 0;
    if (tap == null) {
      tell();
      return null;
    }
    if (!logging) startLog();
    logging = true;
    keyframeWanted = !positionWanted;
    TakeFile open = file;
    Worker to = worker;
    call(() -> {
      // what is before this is not part of the recording
      to.flush();
      to.file = open;
    });
    tell();
    return null;
  }

  private static long usable(File folder) {
    File there = folder.getAbsoluteFile();
    while (there != null && !there.exists()) there = there.getParentFile();
    return there == null ? Long.MAX_VALUE : Disk.free.applyAsLong(there);
  }

  @Override
  public ReplayError stop() {
    if (file == null) return ReplayError.of(ReplayError.Code.NOTHING_BUFFERED);
    finish();
    tell();
    return null;
  }

  /**
   * End the file. This is followed by {@code recordingFinished}.
   */
  private void finish() {
    if (file == null) return;
    TakeFile done = file;
    file = null;
    paused = false;
    FileInfo info = fileInfo;
    Worker to = worker;
    Runnable end = () -> {
      if (to != null) {
        to.flush();
        to.file = null;
      }
      done.finish(info, written -> added(written, done));
    };
    if (tap != null) call(end);
    // nobody else has it between two servers
    else end.run();
    quiet();
  }

  /**
   * Invoked on the file thread when a recording was written.
   */
  private void added(File written, TakeFile from) {
    if (from.problem() != null) {
      EngineImpl.LOG.error("The recording ended early", from.problem());
      context.post(() -> {
        problem = Disk.error(from.problem(), from.free());
        tell();
      });
    }
    if (written == null) return;
    try {
      LibraryItem item = context.find(LibraryIntake.class).added(written);
      context.events().recordingFinished(item);
    } catch (IOException | RuntimeException e) {
      EngineImpl.LOG.error("A recording is not in the library", e);
    }
  }

  /**
   * Check whether the disk still has room.
   */
  private void watchFile() {
    if (file == null) return;
    long free = file.free();
    if (file.problem() != null || free < Disk.STOP) {
      if (file.problem() == null) problem = new ReplayError(ReplayError.Code.DISK_FULL, "", free);
      else problem = Disk.error(file.problem(), free);
      finish();
      return;
    }
    warning = free < Disk.WARN ? new ReplayError(ReplayError.Code.DISK_LOW, "", free) : null;
  }

  @Override
  public void pause() {
    if (file == null || paused) return;
    paused = true;
    TakeFile open = file;
    Worker to = worker;
    if (tap != null) call(() -> {
      to.flush();
      open.pause();
    });
    else open.pause();
    tell();
  }

  @Override
  public void resume() {
    if (file == null || !paused) return;
    paused = false;
    TakeFile open = file;
    if (tap != null) {
      call(open::resume);
      keyframeWanted = !positionWanted;
    } else {
      open.resume();
    }
    tell();
  }

  @Override
  public void cancel() {
    if (file == null) return;
    TakeFile gone = file;
    file = null;
    paused = false;
    Worker to = worker;
    if (tap != null) call(() -> {
      to.file = null;
      gone.delete();
    });
    else gone.delete();
    quiet();
    tell();
  }

  @Override
  public ReplayError clip() {
    return clip(settings().clipTicks);
  }

  @Override
  public ReplayError clip(int lengthTicks) {
    ReplayError no = notNow();
    if (no != null) return no;
    if (!settings().instantReplay || tap == null || worker.ring.firstTick() < 0) return ReplayError.of(ReplayError.Code.NOTHING_BUFFERED);
    clips.press(tick, Math.max(20, Math.min(12_000, lengthTicks)));
    return null;
  }

  @Override
  public ReplayError mark(String label) {
    ReplayError no = notNow();
    if (no != null) return no;
    if (!logging) return ReplayError.of(ReplayError.Code.NOTHING_BUFFERED);
    highlight(HighlightKind.MARKER, label == null ? "" : label, 1);
    return null;
  }

  /**
   * Invoked when the player hits another player.
   */
  void attack(int entity) {
    if (writes()) rules.attack(entity, tick);
  }

  void chatText(String text) {
    if (!writes()) return;
    if (known != null) rules.player(known.player.name);
    rules.chat(text, tick);
  }

  private void status(byte[] packet) {
    if (packet.length < 6 || !writes()) return;
    int entity = (packet[1] & 255) << 24 | (packet[2] & 255) << 16 | (packet[3] & 255) << 8 | packet[4] & 255;
    rules.status(entity, packet[5], entity == game().playerId(), settings().comboHits, tick);
  }

  private void highlight(HighlightKind kind, String label, int count) {
    Highlight found = new Highlight(kind, tick, COLOURS[kind.ordinal()], label, count);
    entry().u8(kind.ordinal()).i32(found.argb).varint(count).string(found.label);
    write(LogType.MARK);
    context.events().highlight(found);
    offers.highlight(found, tick);
  }

  @Override
  public ClipOffer offer() {
    return offers.open();
  }

  @Override
  public void accept() {
    offers.accept();
  }

  @Override
  public void decline() {
    offers.close(OfferEnd.DECLINED);
  }

  @Override
  public RecorderStatus status() {
    EngineSettings s = settings();
    boolean forbidden = problem != null && problem.code == ReplayError.Code.FORBIDDEN;
    boolean live = tap != null && !positionWanted;
    State state = !s.enabled || forbidden ? State.OFF : problem != null ? State.ERROR
        : file != null ? paused ? State.PAUSED : State.RECORDING
        : !s.instantReplay ? State.OFF : live ? State.BUFFERING : State.WAITING;
    int first = live && s.instantReplay ? worker.ring.firstTick() : -1;
    return new RecorderStatus(state, recorded, first < 0 ? 0 : tick - first, first < 0 ? 0 : worker.ring.bytes(),
        file == null ? 0 : file.bytes(), file == null || file.free() == Long.MAX_VALUE ? 0 : file.free(), clips.waiting(),
        problem != null ? problem : warning != null ? warning
            : microphone != null && microphone.failed() ? ReplayError.of(ReplayError.Code.MICROPHONE_FAILED) : null);
  }

  /**
   * Notify the listeners if the state or the problem changed.
   */
  private void tell() {
    RecorderStatus now = status();
    if (now.state == told.state && Objects.equals(now.problem, told.problem)) return;
    told = now;
    context.events().recorderChanged(now);
  }

  /**
   * Invoked when the player left the server.
   *
   * <p>Problems from there do not count for the next one.
   */
  void left() {
    ended();
    problem = warning = null;
    tell();
  }

  /**
   * Stop recording because the module was switched off or the game closes.
   */
  void close(boolean wait) {
    Worker last = worker;
    closing = true;
    finish();
    ended();
    // no packet has come through it yet
    if (next != null) next.detach();
    next = null;
    RecorderStatus off = RecorderStatus.off();
    if (told.state != off.state) context.events().recorderChanged(off);
    told = off;
    if (!wait) return;
    try {
      if (last != null) last.await(5);
      if (!files.close(10)) EngineImpl.LOG.warn("A recording was still being written");
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }
}
