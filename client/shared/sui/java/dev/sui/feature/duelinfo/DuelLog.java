package dev.sui.feature.duelinfo;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import net.minecraft.client.Minecraft;

/**
 * Logs diagnostics for Duel info to {@code logs/sapphire-duel.log}. Only enabled when the game is started with
 * {@code -Dsapphire.duellog=true}.
 *
 * <p>This contains chat, the sidebar and every combat event the tracker reads, with its estimates next to what the game
 * shows, so the estimates can be checked against real fights.
 */
final class DuelLog {
  static final boolean ON = Boolean.getBoolean("sapphire.duellog");
  private static Writer out;
  private static boolean failed;
  private static long flushedAt;
  private static final SimpleDateFormat TIME = new SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT);

  private DuelLog() {}

  static void line(String text) {
    if (!ON || failed) return;
    try {
      if (out == null) {
        File dir = new File(Minecraft.getMinecraft().mcDataDir, "logs");
        dir.mkdirs();
        out = new OutputStreamWriter(new FileOutputStream(new File(dir, "sapphire-duel.log"), true), StandardCharsets.UTF_8);
        out.write("---- " + new Date() + "\n");
      }
      out.write(TIME.format(new Date()));
      out.write(' ');
      out.write(text);
      out.write('\n');
      long now = System.currentTimeMillis();
      if (now - flushedAt > 1000) {
        flushedAt = now;
        out.flush();
      }
    } catch (Throwable error) {
      failed = true;
    }
  }

  static String f(double value) {
    return String.format(Locale.ROOT, "%.2f", value);
  }
}
