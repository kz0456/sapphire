package dev.sui.mixin;

import dev.sui.gui.SapphireCosmetics;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.RenderPlayer;
import net.minecraft.util.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Draws the cape chosen in the Wardrobe on the local player.
 *
 * <p>Without one, the player's OptiFine cape or else the game's own is drawn.
 */
@Mixin(RenderPlayer.class)
public abstract class SapphireCapeMixin {
  @Redirect(method = "renderEquippedItems(Lnet/minecraft/client/entity/AbstractClientPlayer;F)V", require = 0,
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/entity/AbstractClientPlayer;hasCape()Z"))
  private boolean sapphire$hasCape(AbstractClientPlayer player) {
    return SapphireCosmetics.shownCape(player, player.hasCape() ? player.getLocationCape() : null) != null;
  }

  @Redirect(method = "renderEquippedItems(Lnet/minecraft/client/entity/AbstractClientPlayer;F)V", require = 0,
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/entity/AbstractClientPlayer;getLocationCape()Lnet/minecraft/util/ResourceLocation;"))
  private ResourceLocation sapphire$cape(AbstractClientPlayer player) {
    return SapphireCosmetics.shownCape(player, player.hasCape() ? player.getLocationCape() : null);
  }
}
