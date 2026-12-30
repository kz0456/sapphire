package dev.sui.mixin;

import dev.sui.gui.SapphireCosmetics;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.layers.LayerCape;
import net.minecraft.util.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Chooses the texture of the cape layer: a Sapphire cape, or else the player's OptiFine cape, or else the game's own.
 */
@Mixin(LayerCape.class)
public abstract class SapphireCapeMixin {
  @Redirect(method = "doRenderLayer(Lnet/minecraft/client/entity/AbstractClientPlayer;FFFFFFF)V", require = 0,
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/entity/AbstractClientPlayer;getLocationCape()Lnet/minecraft/util/ResourceLocation;"))
  private ResourceLocation sapphire$cape(AbstractClientPlayer player) {
    return SapphireCosmetics.shownCape(player, player.getLocationCape());
  }
}
