package dev.sui.config;

import net.minecraft.entity.Entity;

public final class LegacyPlayerHeight {
  private LegacyPlayerHeight() {}

  public static float bob(Entity player, float partial) {
    // the local player's posY includes the camera's sneak easing
    // actual jumps and the separate step-up movement must not be canceled
    float current = player.yOffset2;
    if (!player.onGround || current > 0.081f) return 0;
    double previous = current + player.posY - player.lastTickPosY;
    if (previous < -0.00001 || previous > 0.081) return current;
    return (float) (previous + partial * (current - previous));
  }
}
