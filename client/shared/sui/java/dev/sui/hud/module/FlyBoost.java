package dev.sui.hud.module;

import net.minecraft.entity.player.PlayerCapabilities;

/**
 * Restores only the speed this boost replaced, on the same player.
 */
final class FlyBoost {
  private PlayerCapabilities owner;
  private float original, applied;

  void apply(PlayerCapabilities abilities, int amount) {
    if (owner != abilities) {
      release();
      owner = abilities;
      original = abilities.getFlySpeed();
    } else if (abilities.getFlySpeed() != applied) {
      original = abilities.getFlySpeed();
    }
    applied = 0.05f * amount;
    abilities.setFlySpeed(applied);
  }

  void release() {
    if (owner == null) return;
    if (owner.getFlySpeed() == applied) owner.setFlySpeed(original);
    owner = null;
  }
}
