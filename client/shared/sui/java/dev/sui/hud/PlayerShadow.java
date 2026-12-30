package dev.sui.hud;

import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.entity.Entity;
import net.minecraft.util.MathHelper;

public final class PlayerShadow {
  private PlayerShadow() {}

  /**
   * The distance the feet move back when crouching.
   *
   * <p>{@code ModelBiped} moves both leg pivots from 0.1 to 4 pixels on the z axis.
   */
  private static final double FOOT_SHIFT = (4.0 - 0.1) / 16 * 0.9375;

  public static double offset(Entity entity, float partial, boolean x) {
    if (!(entity instanceof AbstractClientPlayer) || !entity.isSneaking() || entity.isRiding()) return 0;
    AbstractClientPlayer player = (AbstractClientPlayer) entity;
    if (player.isPlayerSleeping() || !player.isEntityAlive()) return 0;
    float yaw = player.prevRenderYawOffset + partial *
        MathHelper.wrapAngleTo180_float(player.renderYawOffset - player.prevRenderYawOffset);
    float radians = yaw * ((float) Math.PI / 180);
    return FOOT_SHIFT * (x ? MathHelper.sin(radians) : -MathHelper.cos(radians));
  }
}
