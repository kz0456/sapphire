package dev.sui.mixin;

import dev.sui.config.LegacyPlayerHeight;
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
    if (player.isRiding() || player.isPlayerSleeping() || !player.isEntityAlive()) return;
    // the legacy model bends the legs up three pixels without the later body translation
    // RenderPlayer has already lowered remote players by 1/8 of a block
    float down = player.isSneaking() ? 3f / 16f : 0;
    if (player instanceof EntityPlayerSP) {
      down -= LegacyPlayerHeight.bob(player, partial) / 0.9375f;
    } else if (player.isSneaking()) down -= 0.125f / 0.9375f;
    if (down != 0) Gfx.translate(0, down);
  }
}
