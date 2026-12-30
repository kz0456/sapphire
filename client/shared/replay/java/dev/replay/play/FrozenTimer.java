package dev.replay.play;

import net.minecraft.util.Timer;

/**
 * Stops the game from ticking by itself while a replay is open.
 */
public final class FrozenTimer extends Timer {
  public FrozenTimer() {
    super(20);
  }

  @Override
  public void updateTimer() {
    elapsedTicks = 0;
  }
}
