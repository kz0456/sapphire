package dev.sui.hud;

import dev.sapphire.replay.HudValues;
import dev.sapphire.replay.ReplayState;

/**
 * The time of what happens in the game.
 *
 * <p>This is the system clock, or the ticks of a replay, which keeps clicks per second and cooldowns right at any replay
 * speed.
 */
public final class GameClock {
  private static long replayTicks;

  private GameClock() {}

  static void replayTick() { replayTicks++; }

  /**
   * Returns the current time in milliseconds. Must be called on the client thread.
   */
  public static long millis() {
    return ReplayState.scene ? (replayTicks - HudValues.pressAge) * 50L : System.currentTimeMillis();
  }
}
