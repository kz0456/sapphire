package dev.sui.mixin;

import dev.sui.config.GlobalOptions;
import net.minecraft.client.renderer.entity.RenderArrow;
import net.minecraft.entity.projectile.EntityArrow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hides arrows for "Hide arrows in the ground" and "Hide arrows in flight".
 *
 * <p>The arrows still exist and hit, they are only not drawn. Arrows stuck in players and mobs have their own setting, see
 * {@code HideStuckArrowsMixin}. The check runs before another mod can draw the arrow.
 */
@Mixin(value = RenderArrow.class, priority = 500)
public abstract class HideArrowsMixin {
  @Inject(method = "doRender(Lnet/minecraft/entity/projectile/EntityArrow;DDDFF)V", at = @At("HEAD"), cancellable = true, require = 0)
  private void sui$hideArrows(EntityArrow arrow, double x, double y, double z, float yaw, float partialTicks, CallbackInfo ci) {
    if (!GlobalOptions.hideGroundArrows && !GlobalOptions.hideFlyingArrows) return;
    boolean inGround = ((EntityArrowAccessor) arrow).sui$inGround();
    if (inGround ? GlobalOptions.hideGroundArrows : GlobalOptions.hideFlyingArrows) ci.cancel();
  }
}
