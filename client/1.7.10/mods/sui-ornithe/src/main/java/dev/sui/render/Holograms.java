package dev.sui.render;

import net.minecraft.entity.Entity;
import net.minecraft.entity.passive.EntityHorse;
import net.minecraft.entity.projectile.EntityWitherSkull;

/**
 * Recognizes the text holograms of 1.7: a baby horse with an age far below zero, riding a wither skull.
 *
 * <p>The horse's negative size puts its label about 55 blocks below the pair, which floats far above the text and never
 * draws a body.
 */
public final class Holograms {
  private Holograms() {}

  /**
   * Whether the entity is the horse or the skull of a text hologram.
   */
  public static boolean piece(Entity entity) {
    if (entity instanceof EntityWitherSkull) return entity.riddenByEntity != null;
    if (entity.ridingEntity instanceof EntityWitherSkull) return true;
    return entity instanceof EntityHorse && ((EntityHorse) entity).getGrowingAge() < -100000;
  }
}
