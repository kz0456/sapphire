package dev.sui.feature.leveldigits;

import dev.sui.feature.FeatureModule;
import dev.sui.feature.Features;
import dev.sui.hud.Setting;

/**
 * Shows enchantment levels and potion strengths in item tooltips as digits rather than Roman numerals.
 */
public final class LevelDigitsModule extends FeatureModule {
  private final Setting.Toggle digits = add(new Setting.Toggle(
      "Digits instead of numerals", true,
      "Show levels as 1, 2, 3 rather than I, II, III on enchantments and potions"));

  public LevelDigitsModule() {
    super("Numerical Enchantments", true);
  }

  @Override public String category() { return "UTILITY"; }

  /**
   * Returns the module if it exists and it and its option are enabled, or null. Cheap enough for every tooltip line.
   */
  public static LevelDigitsModule active() {
    LevelDigitsModule module = Features.get(LevelDigitsModule.class);
    return module != null && module.enabled() && module.digits.get() ? module : null;
  }

  /**
   * Returns the text for an enchantment level lookup, or null to let the language file answer.
   */
  public String enchantmentLevel(String key) {
    return LevelText.enchantmentLevel(key);
  }

  /**
   * Returns the text for a potion strength lookup, or null to let the language file answer.
   */
  public String potionStrength(String key) {
    return LevelText.potionStrength(key);
  }
}
