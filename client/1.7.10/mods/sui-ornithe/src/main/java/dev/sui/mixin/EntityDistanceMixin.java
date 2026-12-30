package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.sui.config.GlobalOptions;
import dev.sui.render.EntityRange;
import dev.sui.render.Holograms;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Hides entities other than players beyond the "Entity distance" setting.
 *
 * <p>Players and server text holograms are always drawn.
 *
 * <p>This hooks the range test that every entity goes through before it is drawn. Arrows, fireballs, item frames and
 * others replace the narrower {@code isInRangeToRenderDist} without calling the original.
 */
@Mixin(Entity.class)
public abstract class EntityDistanceMixin {
  @Shadow public double posX;
  @Shadow public double posY;
  @Shadow public double posZ;

  /**
   * Changes the result of the range test, which has no side effects.
   *
   * <p>This way, no callback object is created per entity and frame.
   */
  @ModifyReturnValue(method = "isInRangeToRender3d", at = @At("RETURN"), require = 0)
  private boolean sui$entityRange(boolean inRange, double cameraX, double cameraY, double cameraZ) {
    if (!inRange) return false;
    int blocks = GlobalOptions.entityDistance;
    if (!EntityRange.limited(blocks)) return true;
    Object self = this;
    // a hologram floats far above the text it shows, so the limit would hide every line of it
    if (self instanceof EntityPlayer || Holograms.piece((Entity) self)) return true;
    return !EntityRange.tooFar(blocks, posX - cameraX, posY - cameraY, posZ - cameraZ);
  }
}
