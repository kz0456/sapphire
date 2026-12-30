package dev.sui.feature.crashguard;

import dev.sui.Sui;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import net.minecraft.client.Minecraft;
import net.minecraft.crash.CrashReport;
import net.minecraft.util.MinecraftError;
import net.minecraft.util.ReportedException;
import org.apache.logging.log4j.LogManager;

/**
 * Recovers from a crash during play: saves the report, resets the render state, leaves the world when needed and opens
 * the recovery screen.
 *
 * <p>The "give up" crash and a third crash within a few seconds of two caught ones still end the game.
 */
public final class CrashRecovery {
  private static final long BURST_MS = 10_000L;

  private static int caught;
  private static long lastCaughtAt;
  private static long previousCaughtAt;

  private CrashRecovery() {}

  /**
   * Invoked when an error escaped one frame of the game loop.
   *
   * <p>Returns when recovered, and otherwise throws the error again.
   */
  public static void frameFailed(Minecraft mc, Throwable error) {
    if (error instanceof MinecraftError || error instanceof ThreadDeath) throw CrashRecovery.<RuntimeException>sneaky(error);
    toBackend(error);
    boolean recovered = false;
    try {
      recovered = recover(mc, error, null);
    } catch (Throwable recoveryFailed) {
      Sui.reportOnce("CrashPatch recovery", recoveryFailed);
    }
    if (!recovered) throw CrashRecovery.<RuntimeException>sneaky(error);
  }

  /**
   * Invoked when the singleplayer server crashed.
   *
   * @return Whether it was recovered, in which case the caller clears the crash flag.
   */
  public static boolean serverCrashed(Minecraft mc, CrashReport report) {
    toBackend(report.getCrashCause());
    try {
      return recover(mc, null, report);
    } catch (Throwable recoveryFailed) {
      Sui.reportOnce("CrashPatch recovery", recoveryFailed);
      return false;
    }
  }

  /**
   * Sends a game crash to Sapphire's backend, also while the module is off.
   */
  private static void toBackend(Throwable error) {
    try {
      if (error != null) dev.sui.report.CrashReporter.report("game crash", error);
    } catch (Throwable ignored) {
      // reporting is best effort
    }
  }

  private static boolean recover(Minecraft mc, Throwable error, CrashReport serverReport) {
    CrashGuardModule module = CrashGuardModule.instance();
    if (module == null || !module.catching()) return false;
    int number = caught + 1;
    int limit = module.giveUpAtCrash();
    if (number >= limit) return false;
    long now = System.currentTimeMillis();
    if (caught >= 2 && now - previousCaughtAt <= BURST_MS) return false;
    caught = number;
    previousCaughtAt = lastCaughtAt;
    lastCaughtAt = now;

    boolean outOfMemory = error instanceof OutOfMemoryError;
    if (outOfMemory) {
      sendQuit(mc);
      try {
        mc.freeMemory();
      } catch (Throwable ignored) {
        // keep going with whatever memory there is
      }
    }
    CrashReport report = serverReport != null ? serverReport : reportFor(mc, error);
    String text = fullText(report, error);
    File file = save(mc, report);
    try {
      LogManager.getLogger("Sapphire").fatal("Caught a crash and kept the game open:\n" + text);
    } catch (Throwable ignored) {
      // logging must not stop the recovery
    }
    GlRescue.reset(mc);
    if (serverReport != null || outOfMemory || number >= module.leaveFromCrash()) leaveWorld(mc);
    mc.displayGuiScreen(new RecoveryScreen(report, error, text, file, caught, Math.max(0, limit - 1), module.pasteSite()));
    return true;
  }

  private static CrashReport reportFor(Minecraft mc, Throwable error) {
    CrashReport report = error instanceof ReportedException
        ? ((ReportedException) error).getCrashReport()
        : new CrashReport("Unexpected error", error);
    try {
      mc.addGraphicsAndWorldToCrashReport(report);
    } catch (Throwable ignored) {
      // a broken world can fail here, but the report still has the error
    }
    return report;
  }

  private static String fullText(CrashReport report, Throwable error) {
    try {
      return report.getCompleteReport();
    } catch (Throwable failed) {
      return String.valueOf(report.getDescription()) + "\n" + error;
    }
  }

  /**
   * Saves the report unless vanilla already did.
   *
   * @return The file, or null when it could not be written.
   */
  private static File save(Minecraft mc, CrashReport report) {
    try {
      if (report.getFile() != null) return report.getFile();
      File dir = new File(mc.mcDataDir, "crash-reports");
      File file = new File(dir, "crash-" + new SimpleDateFormat("yyyy-MM-dd_HH.mm.ss").format(new Date()) + "-client.txt");
      return report.saveToFile(file) ? file : null;
    } catch (Throwable failed) {
      return null;
    }
  }

  private static void sendQuit(Minecraft mc) {
    try {
      if (mc.theWorld != null) mc.theWorld.sendQuittingDisconnectingPacket();
    } catch (Throwable ignored) {
      // the connection may already be gone
    }
  }

  /**
   * Disconnects and unloads the world, where a failing step does not stop the next.
   */
  static void leaveWorld(Minecraft mc) {
    if (mc.theWorld == null && !mc.isIntegratedServerRunning()) return;
    sendQuit(mc);
    try {
      mc.loadWorld(null);
    } catch (Throwable error) {
      Sui.reportOnce("CrashPatch leave world", error);
    }
  }

  @SuppressWarnings("unchecked")
  private static <T extends Throwable> T sneaky(Throwable error) throws T {
    throw (T) error;
  }
}
