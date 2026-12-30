package dev.sui.mixin;

import net.minecraft.entity.projectile.EntityArrow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Tells whether an arrow is stuck in a block, for the settings that hide arrows.
 */
@Mixin(EntityArrow.class)
public interface EntityArrowAccessor {
  @Accessor("inGround")
  boolean sui$inGround();
}
