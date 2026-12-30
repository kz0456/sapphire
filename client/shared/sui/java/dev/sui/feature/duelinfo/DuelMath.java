package dev.sui.feature.duelinfo;

/**
 * Contains the 1.8 combat formulas Duel info estimates with, in health points (two to a heart).
 *
 * <p>Uses no game classes, so it can be checked on its own. Protection in 1.7 and 1.8 is random per hit, so the estimate
 * uses its average.
 */
final class DuelMath {
  private DuelMath() {}

  /**
   * The kinds of weapon. Their base damage does not include the material, but does include the player's own 1.
   */
  static final int FIST = 0, SWORD = 1, AXE = 2, PICKAXE = 3, SHOVEL = 4;

  /**
   * Returns the damage bonus of a tool's material: WOOD 0, STONE 1, IRON 2, EMERALD (diamond) 3, GOLD 0.
   */
  static float material(String name) {
    if (name == null) return 0;
    switch (name) {
      case "STONE": return 1;
      case "IRON": return 2;
      case "EMERALD": return 3;
      default: return 0;
    }
  }

  /**
   * Returns the attack damage attribute, which is the player's 1 plus the weapon.
   */
  static float weapon(int kind, float material) {
    switch (kind) {
      case SWORD: return 1 + 4 + material;
      case AXE: return 1 + 3 + material;
      case PICKAXE: return 1 + 2 + material;
      case SHOVEL: return 1 + 1 + material;
      default: return 1;
    }
  }

  /**
   * Returns the damage of a melee hit before the target's defences.
   *
   * @param attribute The attack damage attribute, see {@link #weapon}.
   * @param strength The Strength level. 0 means none, and weakness is a negative level.
   */
  static float melee(float attribute, int sharpness, int strength, boolean crit) {
    float f = attribute;
    if (strength > 0) f *= 1 + 1.3f * strength;
    else if (strength < 0) f = Math.max(0, f - 0.5f * -strength);
    if (crit) f *= 1.5f;
    return f + 1.25f * Math.max(0, sharpness);
  }

  /**
   * Returns the damage after a sword block, which halves what gets through, rounding up by half a point.
   */
  static float blocked(float damage) {
    return (1 + damage) * 0.5f;
  }

  /**
   * Returns the damage after armour.
   *
   * @param points The armour points, from 0 to 20.
   */
  static float armour(float damage, int points) {
    return damage * (25 - Math.max(0, Math.min(20, points))) / 25f;
  }

  /**
   * Returns the enchantment protection factor of Protection on one piece: floor((6 + level²) / 3 × 0.75).
   */
  static int protectionFactor(int level) {
    return factor(level, 0.75f);
  }

  /**
   * Returns the factor of Feather Falling against falls, including ender pearl landings: floor((6 + level²) / 3 × 2.5).
   */
  static int featherFactor(int level) {
    return factor(level, 2.5f);
  }

  /**
   * Returns the factor of Fire Protection against burning: floor((6 + level²) / 3 × 1.25).
   */
  static int fireFactor(int level) {
    return factor(level, 1.25f);
  }

  private static int factor(int level, float scale) {
    if (level <= 0) return 0;
    return (int) Math.floor((6 + level * level) / 3f * scale);
  }

  /**
   * The fall damage of landing with an ender pearl.
   *
   * <p>Armour does not count, but Protection and Feather Falling do.
   */
  static final float PEARL = 5;

  /**
   * Returns the average share of damage Protection lets through.
   *
   * <p>The factors add up to at most 25. Each hit then rolls from half of that (rounded up) to all of it, and at most 20
   * counts.
   */
  static float protectionKept(int factor) {
    int f = Math.max(0, Math.min(25, factor));
    if (f == 0) return 1;
    int low = (f + 1) >> 1, span = (f >> 1) + 1;
    float sum = 0;
    for (int i = 0; i < span; i++) sum += (25 - Math.min(20, low + i)) / 25f;
    return sum / span;
  }

  /**
   * Returns the least share of damage Protection lets through (the highest roll): (25 - min(20, factor)) / 25.
   */
  static float protectionKeptMin(int factor) {
    return (25 - Math.min(20, Math.max(0, Math.min(25, factor)))) / 25f;
  }

  /**
   * Returns the most share of damage Protection lets through (the lowest roll, half the factor rounded up).
   */
  static float protectionKeptMax(int factor) {
    int f = Math.max(0, Math.min(25, factor));
    return (25 - Math.min(20, (f + 1) >> 1)) / 25f;
  }

  /**
   * Whether a hit was blocked.
   *
   * <p>The cut is halfway between the most a blocked hit takes and the least an unblocked one does.
   *
   * @param taken The health lost to the hit.
   * @param raw The damage before armour, see {@link #blocked}.
   * @param points The armour points.
   * @param factor The Protection factor.
   */
  static boolean wasBlocked(float taken, float raw, int points, int factor) {
    float blockedMost = armour(blocked(raw), points) * protectionKeptMax(factor);
    float unblockedLeast = armour(raw, points) * protectionKeptMin(factor);
    float cut = blockedMost < unblockedLeast ? (blockedMost + unblockedLeast) / 2
        : (armour(blocked(raw), points) + armour(raw, points)) / 2 * protectionKept(factor);
    return taken < cut;
  }

  /**
   * The tolerance when matching a hit to a range, as health values arrive as rounded floats.
   */
  private static final float FIT = 0.02f;

  /**
   * Returns which range a hit falls in.
   *
   * <p>Where the two ranges overlap, the cut of {@link #wasBlocked} decides.
   *
   * @param taken The health lost to the hit.
   * @param raw The damage before the target's defences.
   * @return 1 if blocked, 0 if not blocked, or -1 for neither (another weapon, a heal in the same moment, or Strength
   *     the target cannot see).
   */
  static int blockFit(float taken, float raw, int points, int factor) {
    float blocked = armour(blocked(raw), points), unblocked = armour(raw, points);
    float keptMin = protectionKeptMin(factor), keptMax = protectionKeptMax(factor);
    boolean b = taken >= blocked * keptMin - FIT && taken <= blocked * keptMax + FIT;
    boolean u = taken >= unblocked * keptMin - FIT && taken <= unblocked * keptMax + FIT;
    if (b && u) return wasBlocked(taken, raw, points, factor) ? 1 : 0;
    return b ? 1 : u ? 0 : -1;
  }

  /**
   * Returns the least health a blocked hit of {@code raw} takes. Anything less came from something weaker.
   */
  static float blockedLeast(float raw, int points, int factor) {
    return armour(blocked(raw), points) * protectionKeptMin(factor) - FIT;
  }

  /**
   * Returns the health an Instant Health splash heals at a squared distance from where it broke. This is nothing from 4
   * blocks.
   */
  static int splashHeal(int amplifier, double distanceSq, boolean direct) {
    if (!direct && distanceSq >= 16) return 0;
    double intensity = direct ? 1 : 1 - Math.sqrt(distanceSq) / 4;
    return (int) (intensity * (4 << Math.max(0, amplifier)) + 0.5);
  }

  /**
   * Whether a potion's damage value is Instant Health, splash or not.
   */
  static boolean healing(int potionDamage) {
    return (potionDamage & 15) == 5;
  }

  static boolean splash(int potionDamage) {
    return (potionDamage & 16384) != 0;
  }

  static int amplifier(int potionDamage) {
    return (potionDamage & 32) != 0 ? 1 : 0;
  }
}
