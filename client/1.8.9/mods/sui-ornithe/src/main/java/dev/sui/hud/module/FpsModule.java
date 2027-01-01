package dev.sui.hud.module;

import dev.sapphire.replay.HudValues;
import dev.sui.hud.Anchor;
import net.minecraft.client.Minecraft;

public final class FpsModule extends ValueModule {
  public FpsModule() { super("FPS", true, Anchor.TOP_LEFT, 5, 5, "FPS", "144", new Range(1000, 1, 60, RED, 144, GREEN)); }

  /**
   * Off in a replay, where this would be the rate it is drawn or exported at.
   */
  @Override protected boolean offInReplay() { return true; }
  @Override protected int recordedAs() { return HudValues.FPS; }
  @Override protected boolean alwaysRecorded() { return true; }
  @Override protected void record(boolean shown) { recordWhole(shown); }
  @Override protected void showRecorded(String fps) { value(Integer.parseInt(fps)); }

  @Override public void tick() {
    value(Minecraft.getDebugFPS());
  }
}
