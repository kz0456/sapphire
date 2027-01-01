package dev.replay.play;

import dev.sapphire.replay.ReplayState;
import java.util.Random;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.crash.CrashReport;
import net.minecraft.crash.CrashReportCategory;
import net.minecraft.util.ReportedException;

/**
 * Where the mixins meet the player session.
 *
 * <p>Must be called on the client thread.
 */
public final class PlayHooks {
  /**
   * Whether only the current screen is drawn, with the world hidden from vanilla.
   */
  public static boolean uiPass;

  /**
   * Whether the viewer waits for another place, which removes the frame limit.
   */
  public static boolean hurry;

  /**
   * The time of day while drawing, or -1 for the recorded one.
   */
  public static int timeOfDay = -1;

  /**
   * Whether the camera is not the player's, in which case vanilla must not move the sound listener.
   */
  public static boolean ownListener;

  /**
   * The seed of randoms created during a replay tick.
   */
  public static long seed;
  private static final Random random = new Random();

  /**
   * The source tick of what is happening in the replay.
   *
   * <p>NaN if nothing is happening or a stored state is being loaded.
   */
  public static double moment = Double.NaN;

  /**
   * Whether the replay is close before the target of a jump, where a sound that starts may still be playing at the
   * target.
   */
  public static boolean near;

  /**
   * The offset from the replay's clock to the one {@code Minecraft.getSystemTime} counts.
   */
  static long clockOffset;
  private static long keptNanos, keptOffset;
  private static int evenClocks;

  /**
   * The milliseconds after which both layers of the enchantment glint (3000 and 4873) and whole minutes align, which is
   * 3.4 days.
   */
  private static final long CLOCK_ROUND = 60_000L * 4873;

  /**
   * How the last place was reached. Used by tests and logs.
   */
  static String lastJump = "";
  static Session session;
  static Consumer<byte[]> voice;
  private static boolean saveOptions;
  private static long lastTick;
  private static double uiTicks;

  private PlayHooks() {}

  /**
   * Returns what {@code Minecraft.getSystemTime} returns inside the scene.
   */
  public static long systemTime() {
    return ReplayState.millis() + clockOffset;
  }

  /**
   * Switch to the clock of an export.
   *
   * <p>It is the same for every export, so that everything which pulses or shines comes out the same.
   */
  static void exportClock() {
    keptNanos = ReplayState.clockNanos;
    keptOffset = clockOffset;
    evenClocks = 0;
    clockOffset = 0;
    ReplayState.clockNanos = CLOCK_ROUND * 1_000_000L;
    ReplayState.generation++;
  }

  /**
   * Move the clock to where most things that follow it start over, such as the enchantment glint.
   *
   * <p>Used at the start of clips in an export.
   */
  static void evenClock() {
    ReplayState.clockNanos = (++evenClocks + 1) * CLOCK_ROUND * 1_000_000L;
  }

  /**
   * Return to the clock from before the export.
   */
  static void previewClock() {
    ReplayState.clockNanos = keptNanos;
    clockOffset = keptOffset;
    ReplayState.generation++;
  }

  /**
   * Invoked at the start of every replay tick.
   */
  public static void seed(long next) {
    seed = next;
    random.setSeed(next);
  }

  /**
   * Replaces {@code Math.random()} in the scene.
   */
  public static double random() {
    return random.nextDouble();
  }

  /**
   * Returns the seed for the random of a new object in the scene.
   */
  public static long nextSeed() {
    return random.nextLong();
  }

  static void reset() {
    uiPass = false;
    hurry = false;
    ownListener = false;
    moment = Double.NaN;
    timeOfDay = -1;
    ReplayState.clipTime = false;
  }

  /**
   * Invoked before vanilla starts to draw a frame while a replay is open.
   */
  public static void frame() {
    Session current = session;
    if (current != null) current.loop();
    if (ReplayState.active) tickScreen();
  }

  /**
   * Returns how far the screen is between two of its ticks.
   */
  public static float uiPartial() {
    return (float) uiTicks;
  }

  static void opened() {
    lastTick = System.nanoTime();
    uiTicks = 0;
  }

  /**
   * Tick the screen 20 times per real second.
   *
   * <p>Vanilla does this in {@code runTick}, which belongs to the replay now.
   */
  private static void tickScreen() {
    long now = System.nanoTime();
    uiTicks = Math.min(3, uiTicks + (now - lastTick) / 5e7);
    lastTick = now;
    while (uiTicks >= 1 && ReplayState.active) {
      uiTicks--;
      session.game().runScheduled();
      Minecraft mc = Minecraft.getMinecraft();
      GuiScreen screen = mc.currentScreen;
      if (screen == null) continue;
      try {
        screen.handleInput();
      } catch (Throwable t) {
        throw crash(t, "Updating screen events", screen);
      }
      screen = mc.currentScreen;
      if (screen == null) continue;
      try {
        screen.updateScreen();
      } catch (Throwable t) {
        throw crash(t, "Ticking screen", screen);
      }
    }
  }

  private static ReportedException crash(Throwable why, String what, GuiScreen screen) {
    CrashReport report = CrashReport.makeCrashReport(why, what);
    CrashReportCategory category = report.makeCategory("Affected screen");
    category.addCrashSection("Screen name", screen.getClass().getName());
    return new ReportedException(report);
  }

  /**
   * Whether the options must not be written because a replay has changed them.
   */
  public static boolean holdOptions() {
    if (!ReplayState.active) return false;
    saveOptions = true;
    return true;
  }

  static void releaseOptions(Minecraft mc) {
    if (saveOptions) mc.gameSettings.saveOptions();
    saveOptions = false;
  }

  /**
   * Whether sounds are silent, either because of a jump or because the viewer muted the preview.
   */
  public static boolean silent() {
    return ReplayState.active && (PlayScene.rolling || PlayScene.muted && ReplayState.scene && !ReplayState.exporting);
  }

  /**
   * Run work with the replayed screen as the game's screen and with the replay's clock.
   */
  static <T> T inScene(Supplier<T> work) {
    Minecraft mc = Minecraft.getMinecraft();
    boolean outer = ReplayState.scene;
    GuiScreen kept = mc.currentScreen;
    if (!outer) mc.currentScreen = PlayScene.screen;
    ReplayState.scene = true;
    try {
      return work.get();
    } finally {
      if (!outer) {
        PlayScene.screen = mc.currentScreen;
        mc.currentScreen = kept;
      }
      ReplayState.scene = outer;
    }
  }
}
