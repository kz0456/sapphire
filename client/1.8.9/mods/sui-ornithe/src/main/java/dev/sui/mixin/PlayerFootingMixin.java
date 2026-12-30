package dev.sui.mixin;

import dev.sui.sapphire.Gfx;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.renderer.entity.RenderPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(RenderPlayer.class)
public abstract class PlayerFootingMixin {
  @Inject(method = "preRenderCallback(Lnet/minecraft/client/entity/AbstractClientPlayer;F)V",
      at = @At("RETURN"), require = 1)
  private void sui$plantFeet(AbstractClientPlayer player, float partial, CallbackInfo ci) {
    if (!player.isSneaking() || player.isRiding() || player.isPlayerSleeping() || !player.isEntityAlive()) return;
    // ModelBiped lowers the body by 0.2 and lifts the legs three pixels
    // undo just the excess, including RenderPlayer's additional drop for other players
    float lift = 0.2f - 3f / 16f;
    if (!(player instanceof EntityPlayerSP)) lift += 0.125f / 0.9375f;
    Gfx.translate(0, -lift);
  }
}
