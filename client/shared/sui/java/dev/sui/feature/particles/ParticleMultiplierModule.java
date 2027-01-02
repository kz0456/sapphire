package dev.sui.feature.particles;

import dev.sui.feature.FeatureModule;
import dev.sui.feature.Features;
import dev.sui.hud.Setting;
import java.util.Arrays;
import java.util.List;

/**
 * Scales the number of client-side particles. Emitters already spawn their children through the regular particle
 * factory.
 */
public final class ParticleMultiplierModule extends FeatureModule {
  private static final String BY_TYPE = "By type";
  private static final String CUSTOM = "Custom";
  private static final List<String> PRESETS = Arrays.asList("All", "Decreased", "Minimal");
  private final Setting.Choice preset = add(Setting.tip(new Setting.Choice("Preset", CUSTOM, CUSTOM, "All", "Decreased", "Minimal"),
      "All, Decreased and Minimal are the same as Minecraft's own particle setting. Custom uses your percentages."));
  private final Setting.Choice mode = add(Setting.tip(new Setting.Choice("Mode", "All particles", "All particles", BY_TYPE),
      "Use one percentage for everything or set each group separately."));
  private final Setting.Slider all = add(new Setting.Slider("All particles (%)", 100, 0, 400, 5,
      "In All particles mode, 0 hides particles, 100 keeps the usual amount and 200 doubles it."));
  private final Setting.Slider critical = amount("Critical hits", "Critical hit sparks");
  private final Setting.Slider magic = amount("Enchanted hits", "Magic critical hit sparks");
  private final Setting.Slider potions = amount("Potions", "Potion and spell effects");
  private final Setting.Slider debris = amount("Blocks and items", "Mining, block breaking and item fragments");
  private final Setting.Slider other = amount("Other particles", "Smoke, flames, splashes and other effects");

  /**
   * The fractional particles carried between calls. These are separate for each group, even in the "All particles"
   * mode.
   */
  private final int[] remainder = new int[5];

  public ParticleMultiplierModule() {
    super("Particle Multiplier", false);
  }

  private Setting.Slider amount(String name, String hint) {
    return grouped(BY_TYPE, add(new Setting.Slider(name + " (%)", 100, 0, 400, 5, hint + " in By type mode.")));
  }

  @Override public String searchWords() { return "crit magic enchanted hits potion effects smoke mining density"; }

  @Override public List<Setting<?>> basicSettings() {
    if (!CUSTOM.equals(preset.get())) return Arrays.asList(preset);
    return BY_TYPE.equals(mode.get()) ? Arrays.asList(preset, mode, critical, magic, potions, debris, other) : Arrays.asList(preset, mode, all);
  }

  /**
   * Returns the particle level the game should use, where 0 is All, 1 is Decreased and 2 is Minimal.
   */
  public static int level(int original) {
    ParticleMultiplierModule module = Features.get(ParticleMultiplierModule.class);
    return module == null || !module.enabled() ? original : Math.max(original, PRESETS.indexOf(module.preset.get()));
  }

  public static int count(String name) {
    ParticleMultiplierModule module = Features.get(ParticleMultiplierModule.class);
    return module == null ? 1 : module.copies(name);
  }

  int copies(String name) {
    if (!enabled() || !CUSTOM.equals(preset.get()) || name == null || "hugeexplosion".equals(name)) return 1;
    switch (name) {
      case "crit": return take(0, critical);
      case "magicCrit": return take(1, magic);
      case "mobSpell": case "mobSpellAmbient": case "spell": case "instantSpell": case "witchMagic":
        return take(2, potions);
      default:
        if (name.startsWith("iconcrack") || name.startsWith("blockcrack") || name.startsWith("blockdust")) {
          return take(3, debris);
        }
        return take(4, other);
    }
  }

  private int take(int group, Setting.Slider amount) {
    int total = remainder[group] + (BY_TYPE.equals(mode.get()) ? amount : all).get().intValue();
    remainder[group] = total % 100;
    return total / 100;
  }
}
