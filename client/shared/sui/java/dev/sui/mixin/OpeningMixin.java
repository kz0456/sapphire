package dev.sui.mixin;

import dev.sui.gui.SapphireMainMenu;
import dev.sui.sapphire.Opening;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Covers the loading of the game with the first picture of Sapphire's opening. The {@code MinecraftMixin} of each version
 * leaves out the game's own.
 */
@Mixin(Minecraft.class)
public abstract class OpeningMixin {
  @Inject(method = "startGame", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;refreshResources()V"), require = 0)
  private void sui$showOpening(CallbackInfo ci) {
    Opening.show();
  }

  @Inject(method = "startGame", at = @At("RETURN"), require = 0)
  private void sui$skipOpening(CallbackInfo ci) {
    // the game can also open by joining a server
    if (!(Minecraft.getMinecraft().currentScreen instanceof SapphireMainMenu)) Opening.end();
  }
}
