package dev.sui.feature.hitfix;

import dev.sui.feature.FeatureModule;
import dev.sui.mixin.NetworkManagerAccessor;
import dev.sui.server.ServerRulesBridge;
import java.util.Objects;
import java.util.concurrent.locks.LockSupport;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.network.NetworkManager;

/**
 * HitFix by rnoincognito (https://github.com/Incognitolol/HitFix-Mod), as its drain: inbound packets are applied at the
 * start of each client tick and of each rendered frame, when any wait. Its server announcement is left out, and it stays
 * off on Elevate servers.
 */
public final class HitFixModule extends FeatureModule {
  private static volatile HitFixModule instance;
  private String lastAddress;
  private boolean relayServer;

  /**
   * How often the queue was applied early, for tests.
   */
  public static volatile long applied;

  /**
   * The timer of the damage tilt, which keeps 1.7.10's timing while HitFix applies hits early.
   */
  public static final HurtClock HURT = new HurtClock();

  public HitFixModule() {
    super("HitFix", false);
    instance = this;
  }

  @Override protected boolean offInReplay() { return true; }

  private static boolean on() {
    HitFixModule m = instance;
    return m != null && m.enabled();
  }

  @Override public boolean serverBlocked() {
    Minecraft mc = Minecraft.getMinecraft();
    ServerData server = mc.getCurrentServerData();
    String address = mc.theWorld != null && !mc.isSingleplayer() && server != null ? server.serverIP : null;
    if (!Objects.equals(address, lastAddress)) {
      lastAddress = address;
      relayServer = ServerRulesBridge.isRelayServer(address);
    }
    return relayServer || super.serverBlocked();
  }

  /**
   * Applies what the server has sent so far.
   *
   * @param betweenTicks Whether this is before a frame rather than at the start of a tick.
   */
  public static void applyWaitingPackets(boolean betweenTicks) {
    if (!on()) {
      HURT.reset();
      return;
    }
    Minecraft mc = Minecraft.getMinecraft();
    if (mc.theWorld == null || mc.thePlayer == null) return;
    // a paused singleplayer world keeps its packets for later, as in the game
    if (mc.isSingleplayer() && mc.currentScreen != null && mc.currentScreen.doesGuiPauseGame()) return;
    NetHandlerPlayClient handler = mc.getNetHandler();
    if (handler == null) return;
    NetworkManager connection = handler.getNetworkManager();
    if (connection == null || !connection.isChannelOpen()) return;
    // the step also flushes the connection, which wakes the network thread, so it is only taken when a packet waits
    if (((NetworkManagerAccessor) connection).sui$receivedPackets().isEmpty()) return;
    net.minecraft.client.entity.EntityClientPlayerMP player = mc.thePlayer;
    int before = player.hurtTime;
    connection.processReceivedPackets();
    applied++;
    if (mc.thePlayer == player) HURT.drained(before, player.hurtTime, betweenTicks);
    else HURT.reset();
  }

  /**
   * The main thread while it waits out the frame rate cap.
   *
   * <p>The network thread wakes it when a packet is queued.
   */
  private static volatile Thread waiter;
  private static volatile boolean queued;
  private static long nextFrame;

  /**
   * How long parking for 1 ms really takes, averaged like in LWJGL's Sync.
   *
   * <p>The last part of the wait is spun with yields.
   */
  private static long parkTime = 1_100_000L;

  /**
   * Invoked when the network thread queued a packet for the main thread.
   */
  public static void packetQueued() {
    queued = true;
    Thread t = waiter;
    if (t != null) LockSupport.unpark(t);
  }

  /**
   * Waits out the frame rate cap, but applies packets that arrive during the wait at once.
   *
   * <p>The frame timing matches Display.sync, where the next frame starts 1/fps after this one was due.
   *
   * @return False when HitFix is off or no world is open, in which case the game's own wait runs.
   */
  public static boolean frameLimit(int fps) {
    Minecraft mc = Minecraft.getMinecraft();
    if (fps <= 0 || !on() || mc.theWorld == null) return false;
    long frame = 1_000_000_000L / fps;
    long start = System.nanoTime();
    // after a lower cap or a stall, do not wait longer than one frame
    if (nextFrame - start > frame) nextFrame = start + frame;
    waiter = Thread.currentThread();
    try {
      for (;;) {
        if (queued) {
          queued = false;
          applyWaitingPackets(true);
        }
        long now = System.nanoTime();
        long left = nextFrame - now;
        if (left <= 0) break;
        if (left > parkTime) {
          LockSupport.parkNanos(1_000_000L);
          // a packet cuts a park short, so only full parks count
          if (!queued) parkTime = Math.min(20_000_000L, Math.max(500_000L, (parkTime * 7 + System.nanoTime() - now) / 8));
        } else {
          Thread.yield();
        }
      }
    } finally {
      waiter = null;
    }
    nextFrame = Math.max(nextFrame + frame, System.nanoTime());
    return true;
  }

  /**
   * Invoked at the start of a client tick, where 1.7.10 applies packets (see {@link HurtClock}).
   */
  public static void startTick() {
    HURT.tickStart();
  }

  /**
   * Returns the hurt timer that the damage tilt uses for {@code entity}.
   */
  public static int tiltTimer(Object entity, int hurtTime) {
    return on() && entity == Minecraft.getMinecraft().thePlayer ? HURT.value(hurtTime) : hurtTime;
  }
}
