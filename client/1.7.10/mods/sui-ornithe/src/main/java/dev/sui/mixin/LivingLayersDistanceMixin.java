package dev.sui.mixin;

import dev.sui.render.EntityCull;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.RenderPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Hides the extra layers of distant players (armor, held items, capes, hats) for the "Entity detail distance" setting.
 *
 * <p>RenderPlayer draws armor in shouldRenderPass and everything else in renderEquippedItems.
 */
@Mixin(RenderPlayer.class)
public abstract class LivingLayersDistanceMixin {
  @Inject(method = "shouldRenderPass(Lnet/minecraft/client/entity/AbstractClientPlayer;IF)I", at = @At("HEAD"), cancellable = true, require = 0)
  private void sui$farArmor(AbstractClientPlayer player, int pass, float partialTicks, CallbackInfoReturnable<Integer> cir) {
    if (EntityCull.farLayers(player)) cir.setReturnValue(-1);
  }

  @Inject(method = "renderEquippedItems(Lnet/minecraft/client/entity/AbstractClientPlayer;F)V", at = @At("HEAD"), cancellable = true, require = 0)
  private void sui$farEquipment(AbstractClientPlayer player, float partialTicks, CallbackInfo ci) {
    if (EntityCull.farLayers(player)) ci.cancel();
  }
}
