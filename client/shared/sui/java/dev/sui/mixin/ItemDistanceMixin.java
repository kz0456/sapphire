package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.sui.config.GlobalOptions;
import dev.sui.render.EntityCull;
import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.item.EntityXPOrb;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Hides dropped items and experience orbs beyond the "Dropped item distance". Vanilla draws them up to 64 blocks away.
 */
@Mixin(Entity.class)
public abstract class ItemDistanceMixin {
  /**
   * Changes the result of the range test, which has no side effects.
   *
   * <p>This way, no callback object is created per entity and frame.
   */
  @ModifyReturnValue(method = "isInRangeToRenderDist", at = @At("RETURN"), require = 0)
  private boolean sui$itemRange(boolean inRange, double distanceSq) {
    if (!inRange) return false;
    Object self = this;
    if (!(self instanceof EntityItem || self instanceof EntityXPOrb)) return true;
    int blocks = GlobalOptions.itemDistance;
    boolean tooFar = blocks < 64 && blocks > 0 && distanceSq > (double) blocks * blocks;
    return !tooFar && !EntityCull.skip((Entity) self);
  }
}
