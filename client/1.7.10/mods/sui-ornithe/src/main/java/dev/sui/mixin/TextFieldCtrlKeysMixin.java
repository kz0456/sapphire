package dev.sui.mixin;

import dev.sui.input.Letters;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import org.lwjgl.input.Keyboard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Makes Ctrl+A, C, V and X work in text fields.
 *
 * <p>1.7.10 recognizes them only by the control character typed with them (1, 3, 22, 24), and SDL types none while Ctrl is
 * held. The matching control character is passed on when a key comes without one.
 */
@Mixin(GuiTextField.class)
public abstract class TextFieldCtrlKeysMixin {
  @Inject(method = "textboxKeyTyped", at = @At("HEAD"), cancellable = true, require = 0)
  private void sui$ctrlKeys(char typed, int key, CallbackInfoReturnable<Boolean> cir) {
    if (typed != 0 || !GuiScreen.isCtrlKeyDown()) return;
    char control;
    switch (Letters.of(key)) {
      case Keyboard.KEY_A: control = 1; break;
      case Keyboard.KEY_C: control = 3; break;
      case Keyboard.KEY_V: control = 22; break;
      case Keyboard.KEY_X: control = 24; break;
      default: return;
    }
    cir.setReturnValue(((GuiTextField) (Object) this).textboxKeyTyped(control, key));
  }
}
