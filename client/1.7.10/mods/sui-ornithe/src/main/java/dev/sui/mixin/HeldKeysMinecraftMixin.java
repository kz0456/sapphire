package dev.sui.mixin;

import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalBooleanRef;
import dev.sui.Sui;
import dev.sui.input.HeldKeys;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Counts the keys that are still held after a screen closes as held again (see {@link HeldKeys}).
 *
 * <p>Whether a screen was open is remembered at the start of the call, so this only acts on a real close and after other
 * mods have picked the screen.
 */
@Mixin(Minecraft.class)
public abstract class HeldKeysMinecraftMixin {
  @Inject(method = "displayGuiScreen", at = @At("HEAD"), require = 0)
  private void sui$heldKeysBefore(GuiScreen screen, CallbackInfo ci, @Share("screenWasOpen") LocalBooleanRef screenWasOpen) {
    screenWasOpen.set(((Minecraft) (Object) this).currentScreen != null);
  }

  @Inject(method = "displayGuiScreen",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;setIngameFocus()V", shift = At.Shift.AFTER),
      require = 0)
  private void sui$heldKeysAfter(GuiScreen screen, CallbackInfo ci, @Share("screenWasOpen") LocalBooleanRef screenWasOpen) {
    if (!screenWasOpen.get()) return;
    try {
      HeldKeys.matchKeyboard((Minecraft) (Object) this);
    } catch (Throwable error) {
      Sui.reportOnce("held keys after screen", error);
    }
  }
}
