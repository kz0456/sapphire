package dev.sui.feature.centerinventory;

import dev.sui.feature.FeatureModule;
import dev.sui.feature.Features;

/**
 * Keeps the inventory centered while potion effects are active.
 *
 * <p>Vanilla moves the inventory screen to the right to make room for its effect list on the left
 * ({@code InventoryEffectRenderer}). With Sapphire's effect boxes that just looks off-centre.
 *
 * <p>Shown on the settings GENERAL tab ({@code ModuleMenu.SETTINGS_HOME}) and enabled by default.
 */
public final class CenterInventoryModule extends FeatureModule {
  public CenterInventoryModule() { super("Auto Center Inventory", true); }

  @Override public String category() { return "UTILITY"; }

  /**
   * Whether the inventory should stay centered.
   */
  public static boolean on() {
    try {
      CenterInventoryModule module = Features.get(CenterInventoryModule.class);
      return module != null && module.enabled();
    } catch (Throwable failure) {
      return false;
    }
  }
}
