package dev.sui.mixin;

import dev.sui.gui.AnimationsScreen;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiVideoSettings;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GuiVideoSettings.class)
public abstract class AnimationsGuiVideoSettingsMixin extends GuiScreen {
  private static final int SUI_ANIMATIONS = 19042;

  @Inject(method = "initGui", at = @At("RETURN"), require = 0)
  private void sui$addAnimationsButton(CallbackInfo ci) {
    buttonList.add(new GuiButton(SUI_ANIMATIONS, width / 2 - 100, height - 52, 200, 20, dev.sapphire.text.T.t("Animations...")));
    for (Object object : buttonList) {
      GuiButton button = (GuiButton) object;
      if (button.id == 200) button.yPosition = height - 28;
    }
  }

  @Inject(method = "actionPerformed", at = @At("HEAD"), cancellable = true, require = 0)
  private void sui$openAnimations(GuiButton button, CallbackInfo ci) {
    if (button.id == SUI_ANIMATIONS) {
      mc.displayGuiScreen(new AnimationsScreen(this));
      ci.cancel();
    }
  }
}
