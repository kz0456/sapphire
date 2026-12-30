package dev.sui.render;

import dev.sui.config.GlobalOptions;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;

/**
 * Skips the enchantment glint on distant players, mobs and dropped items, for the "Glint distance" setting.
 */
public final class GlintDistance {
  private static Entity current;

  private GlintDistance() {}

  public static void begin(Entity entity) {
    current = entity;
  }

  public static void end() {
    current = null;
  }

  /**
   * Whether to skip the glint of the entity being drawn.
   *
   * <p>Armor on 1.7.10 asks isItemEnchanted, which the game also uses outside drawing.
   */
  public static boolean skipInWorld() {
    return current != null && skip();
  }

  /**
   * Whether to skip a glint.
   *
   * <p>The hand and every GUI have no entity being drawn around them, so they always keep theirs.
   */
  public static boolean skip() {
    Entity entity = current;
    // the No Glint mod, which removes the glint everywhere or only in the world
    dev.sui.feature.noglint.NoGlintModule off = dev.sui.feature.noglint.NoGlintModule.active();
    if (off != null && (entity == null ? off.hand.get() : off.world.get())) return true;
    int blocks = GlobalOptions.glintDistance;
    if (blocks >= 64 || entity == null) return false;
    Entity viewer = Minecraft.getMinecraft().getRenderViewEntity();
    return viewer != null && entity != viewer && entity.getDistanceSqToEntity(viewer) > (double) blocks * blocks;
  }
}
