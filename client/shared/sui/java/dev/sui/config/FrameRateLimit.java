package dev.sui.config;

import net.minecraft.client.settings.GameSettings;

public final class FrameRateLimit {
  public static final int MIN = 30;
  public static final int MAX = 2000;
  public static final int STEP = 10;
  public static final int UNLIMITED = MAX + STEP;

  /**
   * Earlier saved values of "Unlimited". This was 260 in vanilla, then 1010 when the cap went up to 1,000.
   */
  private static final int LEGACY_UNLIMITED = 260, OLD_UNLIMITED = 1010;

  private FrameRateLimit() {}

  /**
   * Converts vanilla's unlimited (260) to Sapphire's, and keeps any other value in range. Run once per game folder.
   */
  static void migrate(GameSettings settings) {
    int previous = settings.limitFramerate;
    int cap = previous == LEGACY_UNLIMITED || previous == OLD_UNLIMITED ? UNLIMITED : Math.max(MIN, Math.min(UNLIMITED, previous));
    save(settings, previous, cap);
  }

  /**
   * Keeps unlimited saved as 1010 unlimited after the cap rose to 2,000.
   *
   * <p>Run once per game folder that already had the first step.
   */
  static void migrateRaisedCap(GameSettings settings) {
    int previous = settings.limitFramerate;
    save(settings, previous, previous == OLD_UNLIMITED ? UNLIMITED : previous);
  }

  private static void save(GameSettings settings, int previous, int cap) {
    if (cap == previous) return;
    settings.limitFramerate = cap;
    settings.saveOptions();
  }
}
