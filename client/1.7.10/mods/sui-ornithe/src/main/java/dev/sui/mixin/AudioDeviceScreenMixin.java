package dev.sui.mixin;

import dev.sui.feature.audio.AudioDevices;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiScreenOptionsSounds;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Adds the audio device to Music & Sounds, in the row that is free below the sliders.
 */
@Mixin(GuiScreenOptionsSounds.class)
public abstract class AudioDeviceScreenMixin extends GuiScreen {
  private static final int DEVICE = 99;

  @Inject(method = "initGui", at = @At("RETURN"))
  private void sui$addDevice(CallbackInfo ci) {
    buttonList.add(new GuiButton(DEVICE, width / 2 - 155, height / 6 + 108, 310, 20, AudioDevices.label()));
  }

  @Inject(method = "actionPerformed", at = @At("HEAD"))
  private void sui$nextDevice(GuiButton button, CallbackInfo ci) {
    if (button.id != DEVICE) return;
    AudioDevices.chooseNext();
    button.displayString = AudioDevices.label();
    mc.gameSettings.saveOptions();
  }
}
