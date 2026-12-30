package dev.sui.feature.hotbarwheel;

import dev.sui.feature.FeatureModule;
import dev.sui.feature.Features;
import dev.sui.hud.Setting;

/**
 * Changes what one turn of the mouse wheel does to the hotbar selection while playing.
 *
 * <p>With every option off, the game's own wheel handling is left untouched.
 */
public final class HotbarWheelModule extends FeatureModule {
  private static final String GROUP = "Mouse wheel";

  private final Setting.Toggle locked = grouped(GROUP, add(new Setting.Toggle(
      "Wheel does not change slot", false, "Turning the wheel leaves the selected hotbar slot alone")));
  private final Setting.Toggle flipped = grouped(GROUP, add(new Setting.Toggle(
      "Flip wheel direction", false, "Wheel up goes right along the hotbar, wheel down goes left")));
  private final Setting.Toggle clamped = grouped(GROUP, add(new Setting.Toggle(
      "Stop at the ends", false, "Stay on the first or last slot instead of wrapping to the other side")));

  public HotbarWheelModule() {
    super("Scroll Tweaks", true);
  }

  @Override protected boolean offInReplay() { return true; }

  @Override public String category() { return "UTILITY"; }

  /**
   * Returns the module if it exists and is enabled, or null.
   */
  public static HotbarWheelModule active() {
    HotbarWheelModule module = Features.get(HotbarWheelModule.class);
    return module != null && module.enabled() ? module : null;
  }

  /**
   * Whether at least one option changes the wheel. If not, the vanilla step should run.
   */
  public boolean replacesVanilla() {
    return locked.get() || flipped.get() || clamped.get();
  }

  /**
   * Returns the slot to select after a wheel event.
   */
  public int slotAfter(int slot, int delta) {
    return WheelStep.apply(slot, delta, locked.get(), flipped.get(), clamped.get());
  }
}
