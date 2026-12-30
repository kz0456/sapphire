package dev.sui.mixin;

import dev.sui.config.OptimalPreset;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Applies Sapphire's optimal video settings for a new player once the game has started.
 *
 * <p>Whether they are new is decided before it loads.
 */
@Mixin(Minecraft.class)
public abstract class OptimalPresetMinecraftMixin {
  @Inject(method = "startGame", at = @At("HEAD"), require = 0)
  private void sui$noticeConfig(CallbackInfo ci) {
    OptimalPreset.noticeConfig();
  }

  @Inject(method = "startGame", at = @At("RETURN"), require = 0)
  private void sui$optimalForNewPlayer(CallbackInfo ci) {
    OptimalPreset.firstLaunch();
  }
}
