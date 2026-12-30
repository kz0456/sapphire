package dev.sui.config;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * The config keys and display names of the animation settings.
 */
public final class AnimationOptions {
  public static final String[] OTHER_KEYS = {"water_animation", "lava_animation", "fire_animation",
      "portal_animation", "redstone_dust", "rain_snow", "sky_clouds", "void_particles",
      "item_block_break", "damage_numbers", "sun_moon", "stars", "terrain_fog", "fluid_fog"};
  public static final String[] OTHER_NAMES = {"Water animation", "Lava animation", "Fire animation",
      "Portal animation", "Redstone dust", "Rain / snow", "Sky / clouds drift", "Void particles",
      "Item / block break particles", "Damage numbers", "Sun and moon", "Stars", "Distance fog", "Fog in water and lava"};

  /**
   * Whether the distance fog row is off and the camera is not in a liquid.
   *
   * <p>Set each frame by the fog hook.
   */
  public static volatile boolean distanceFogCleared;

  private AnimationOptions() {}

  /**
   * Every particle name that RenderGlobal.doSpawnParticle knows in 1.7.10, with its display name.
   */
  public static final String[][] PARTICLES = {
      {"hugeexplosion", "Huge explosion"}, {"largeexplode", "Large explosion"}, {"fireworksSpark", "Firework spark"},
      {"bubble", "Bubble"}, {"suspended", "Suspended"}, {"depthsuspend", "Depth suspend"}, {"townaura", "Town aura"},
      {"crit", "Crit"}, {"magicCrit", "Magic crit"}, {"smoke", "Smoke"}, {"mobSpell", "Mob spell"},
      {"mobSpellAmbient", "Mob spell ambient"}, {"spell", "Spell"}, {"instantSpell", "Instant spell"},
      {"witchMagic", "Witch magic"}, {"note", "Note"}, {"portal", "Portal"}, {"enchantmenttable", "Enchantment table"},
      {"explode", "Explosion"}, {"flame", "Flame"}, {"lava", "Lava"}, {"footstep", "Footstep"}, {"splash", "Splash"},
      {"wake", "Wake"}, {"largesmoke", "Large smoke"}, {"cloud", "Cloud"}, {"reddust", "Redstone"},
      {"snowballpoof", "Snowball"}, {"dripWater", "Drip water"}, {"dripLava", "Drip lava"}, {"snowshovel", "Snow shovel"},
      {"slime", "Slime"}, {"heart", "Heart"}, {"angryVillager", "Angry villager"}, {"happyVillager", "Happy villager"},
      {"iconcrack", "Item crack"}, {"blockcrack", "Block crack"}, {"blockdust", "Block dust"}
  };

  /**
   * The settings key of each particle name.
   */
  private static final Map<String, String> PARTICLE_KEYS = new HashMap<>();
  static {
    for (String[] particle : PARTICLES) {
      PARTICLE_KEYS.put(particle[0], "particle." + particle[0].toLowerCase(Locale.ROOT));
    }
  }

  /**
   * Returns the particle name without the numbers that 1.7.10 adds to item and block cracks ("iconcrack_260_0").
   */
  private static String baseName(String particle) {
    int cut = particle.indexOf('_');
    return cut > 0 ? particle.substring(0, cut) : particle;
  }

  public static String particleKey(String particle) {
    return keyForBase(baseName(particle));
  }

  private static String keyForBase(String base) {
    String key = PARTICLE_KEYS.get(base);
    return key != null ? key : "particle." + base.toLowerCase(Locale.ROOT);
  }

  public static boolean particleEnabled(String particle) {
    String base = baseName(particle);
    if (!GlobalOptions.animationEnabled(keyForBase(base))) return false;
    if ("reddust".equals(base) && !GlobalOptions.animationEnabled("redstone_dust")) return false;
    if (("suspended".equals(base) || "depthsuspend".equals(base)) && !GlobalOptions.animationEnabled("void_particles")) return false;
    return !isBreak(base) || GlobalOptions.animationEnabled("item_block_break");
  }

  private static boolean isBreak(String base) {
    return "iconcrack".equals(base) || "blockcrack".equals(base) || "blockdust".equals(base);
  }
}
