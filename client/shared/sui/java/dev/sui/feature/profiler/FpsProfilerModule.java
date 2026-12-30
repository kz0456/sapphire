package dev.sui.feature.profiler;

import dev.sui.feature.FeatureModule;
import dev.sui.hud.Setting;
import net.minecraft.client.settings.KeyBinding;

/**
 * Records what the game spends its time on while playing, and saves a text report.
 *
 * <p>Recording is started and stopped with the key on this card, which has no default. The key row edits the "Toggle FPS
 * profiler" key that Sapphire registers at start.
 */
public final class FpsProfilerModule extends FeatureModule {
  public final Setting.Toggle showIndicator = add(new Setting.Toggle(
      "Show recording message", true,
      "While recording, a red PROFILING message is shown at the top of the screen. The profiler measures frame times, GPU time per phase "
          + "(world, entities, particles, GUI) and which mod the game thread is busy in, and saves a report to config/sapphire-profile-<time>.txt"));

  private final Setting.Key keyRow = add(new Setting.Key(
      "Profiler key", 0, "Click, then press the key that starts and stops recording; Escape clears it"));

  public FpsProfilerModule() {
    super("FPS Profiler", true);
    keyRow.bind(new Setting.Key.Binding() {
      @Override public int get() {
        KeyBinding key = key();
        return key == null ? 0 : key.getKeyCode();
      }

      @Override public void set(int code) {
        KeyBinding key = key();
        if (key == null || key.getKeyCode() == code) return;
        key.setKeyCode(code);
        KeyBinding.resetKeyBindingArrayAndHash();
        if (mc.gameSettings != null) mc.gameSettings.saveOptions();
      }
    });
  }

  @Override protected boolean offInReplay() { return true; }

  /**
   * Returns the profiler key Sapphire adds to the game's keys on the first tick, or null before that.
   */
  private KeyBinding key() {
    if (mc.gameSettings == null || mc.gameSettings.keyBindings == null) return null;
    for (KeyBinding key : mc.gameSettings.keyBindings)
      if ("Toggle FPS profiler".equals(key.getKeyDescription())) return key;
    return null;
  }

  @Override public String category() { return "UTILITY"; }
}
