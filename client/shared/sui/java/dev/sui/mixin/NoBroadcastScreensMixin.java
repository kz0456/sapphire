package dev.sui.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.stream.GuiStreamOptions;
import net.minecraft.client.gui.stream.GuiStreamUnavailable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Prevents the Twitch screens from opening.
 */
@Mixin(Minecraft.class)
public abstract class NoBroadcastScreensMixin {
  @Inject(method = "displayGuiScreen", at = @At("HEAD"), cancellable = true, require = 0)
  private void sui$noBroadcastScreens(GuiScreen screen, CallbackInfo ci) {
    if (screen instanceof GuiStreamOptions || screen instanceof GuiStreamUnavailable) ci.cancel();
  }
}
