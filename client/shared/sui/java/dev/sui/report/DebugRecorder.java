package dev.sui.report;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import net.minecraft.client.Minecraft;

/**
 * Records how the game performs for "Record a debug session" of the launcher, which sets -Dsapphire.debug=true.
 *
 * <p>One line per second is written to logs/sapphire-debug-<time>.csv for SEND LOGS. The launcher records the GPU and CPU
 * of the system next to it. This only costs a few counters per frame, and nothing while it is off.
 */
public final class DebugRecorder {
  private static final boolean ON = Boolean.getBoolean("sapphire.debug");
  private static PrintWriter out;
  private static boolean failed;
  private static long started, secondStart, lastFrame, sumNs, maxNs, gcCount0 = -1, gcMs0;
  private static int frames;

  private DebugRecorder() {}

  public static boolean active() {
    return ON && !failed;
  }

  /**
   * Invoked every frame.
   */
  public static void frame() {
    if (!ON || failed) return;
    try {
      long now = System.nanoTime();
      if (out == null) open(now);
      if (lastFrame != 0) {
        long d = now - lastFrame;
        sumNs += d;
        if (d > maxNs) maxNs = d;
        frames++;
      }
      lastFrame = now;
      if (now - secondStart >= 1_000_000_000L) {
        line(now);
        secondStart = now;
        frames = 0;
        sumNs = 0;
        maxNs = 0;
      }
    } catch (Throwable t) {
      failed = true;
    }
  }

  private static void open(long now) throws Exception {
    Minecraft mc = Minecraft.getMinecraft();
    File dir = new File(mc.mcDataDir, "logs");
    dir.mkdirs();
    File file = new File(dir, "sapphire-debug-" + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(new Date()) + ".csv");
    out = new PrintWriter(new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8));
    String gl = "";
    try {
      gl = org.lwjgl.opengl.GL11.glGetString(org.lwjgl.opengl.GL11.GL_RENDERER) + " / " + org.lwjgl.opengl.GL11.glGetString(org.lwjgl.opengl.GL11.GL_VERSION);
    } catch (Throwable ignored) {
    }
    out.println("# Sapphire debug session: minecraft " + LogSender.MINECRAFT + ", java " + System.getProperty("java.version")
        + ", max heap " + (Runtime.getRuntime().maxMemory() >> 20) + " MB, cores " + Runtime.getRuntime().availableProcessors()
        + ", renderer vulkan, gl " + gl.replace(',', ' '));
    out.println("time,uptime_s,frames,fps,avg_ms,max_ms,chunk_updates,renders,entities,heap_mb,gc_count,gc_ms,place,render_distance,max_fps,screen");
    out.flush();
    started = now;
    secondStart = now;
  }

  private static void line(long now) {
    Minecraft mc = Minecraft.getMinecraft();
    double seconds = (now - secondStart) / 1e9;
    long gcCount = 0, gcMs = 0;
    for (GarbageCollectorMXBean gc : ManagementFactory.getGarbageCollectorMXBeans()) {
      gcCount += Math.max(0, gc.getCollectionCount());
      gcMs += Math.max(0, gc.getCollectionTime());
    }
    long dCount = gcCount0 < 0 ? 0 : gcCount - gcCount0, dMs = gcCount0 < 0 ? 0 : gcMs - gcMs0;
    gcCount0 = gcCount;
    gcMs0 = gcMs;
    Runtime rt = Runtime.getRuntime();
    String renders = "", entities = "";
    try {
      if (mc.renderGlobal != null && mc.theWorld != null) {
        renders = mc.renderGlobal.getDebugInfoRenders();
        entities = mc.renderGlobal.getDebugInfoEntities();
      }
    } catch (Throwable ignored) {
    }
    String place = mc.theWorld == null ? "menu" : mc.isSingleplayer() ? "singleplayer" : "multiplayer";
    String screen = mc.currentScreen == null ? "" : mc.currentScreen.getClass().getName();
    out.println(new SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(new Date()) + "," + Math.round((now - started) / 1e9) + "," + frames + ","
        + Math.round(frames / seconds) + "," + fmt(frames == 0 ? 0 : sumNs / 1e6 / frames) + "," + fmt(maxNs / 1e6) + ","
        + number(chunkUpdates()) + "," + csv(renders) + "," + csv(entities) + "," + ((rt.totalMemory() - rt.freeMemory()) >> 20) + ","
        + dCount + "," + dMs + "," + place + "," + mc.gameSettings.renderDistanceChunks + "," + mc.gameSettings.limitFramerate + "," + csv(screen));
    out.flush();
  }

  /**
   * Returns the chunk updates of the last second from Minecraft's own debug line, such as "60 fps, 12 chunk updates".
   */
  private static String chunkUpdates() {
    try {
      return Minecraft.getMinecraft().debug;
    } catch (Throwable t) {
      return "";
    }
  }

  private static String number(String debug) {
    java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d+) chunk update").matcher(debug == null ? "" : debug);
    return m.find() ? m.group(1) : "";
  }

  private static String fmt(double v) {
    return String.format(Locale.ROOT, "%.2f", v);
  }

  private static String csv(String s) {
    if (s == null) return "";
    return "\"" + s.replace("\"", "'") + "\"";
  }
}
