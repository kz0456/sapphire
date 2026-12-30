package dev.sui.config;

import dev.sui.Sui;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;

/**
 * Runs one-time frame rate fixes. Each runs once per game folder and is remembered in
 * {@code config/sapphire-migrations.txt}.
 */
public final class Migrations {
  /**
   * Vanilla's unlimited (260) became Sapphire's.
   */
  private static final String EXTENDED_FRAME_LIMIT = "extended-frame-limit";

  /**
   * The cap rose from 1,000 to 2,000 on 2026-12-21, so unlimited moved from 1010 to 2010.
   */
  private static final String RAISED_FRAME_LIMIT = "frame-limit-2000";

  private Migrations() {}

  public static void run() {
    try {
      File file = new File(Minecraft.getMinecraft().mcDataDir, "config/sapphire-migrations.txt");
      List<String> done = file.isFile() ? Files.readAllLines(file.toPath(), StandardCharsets.UTF_8) : new ArrayList<>();
      StringBuilder added = new StringBuilder();
      if (!done.contains(EXTENDED_FRAME_LIMIT)) {
        FrameRateLimit.migrate(Minecraft.getMinecraft().gameSettings);
        added.append(EXTENDED_FRAME_LIMIT).append(System.lineSeparator());
      } else if (!done.contains(RAISED_FRAME_LIMIT)) {
        FrameRateLimit.migrateRaisedCap(Minecraft.getMinecraft().gameSettings);
      }
      if (!done.contains(RAISED_FRAME_LIMIT)) added.append(RAISED_FRAME_LIMIT).append(System.lineSeparator());
      if (added.length() == 0) return;
      Files.createDirectories(file.toPath().getParent());
      Files.write(file.toPath(), added.toString().getBytes(StandardCharsets.UTF_8),
          StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    } catch (Throwable error) {
      Sui.reportOnce("settings migration", error);
    }
  }
}
