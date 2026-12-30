package dev.sui.mixin;

import dev.sui.gui.VideoSettingsScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Replaces every way to the game's own Video Settings.
 */
@Mixin(Minecraft.class)
public abstract class VideoSettingsRedirectMixin {
  @ModifyVariable(method = "displayGuiScreen", at = @At("HEAD"), argsOnly = true, require = 0)
  private GuiScreen sui$vanillaVideoSettings(GuiScreen screen) {
    return VideoSettingsScreen.replace(screen);
  }
}
