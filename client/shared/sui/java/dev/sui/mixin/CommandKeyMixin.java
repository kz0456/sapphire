package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalBooleanRef;
import net.minecraft.client.Minecraft;
import org.lwjgl.input.Keyboard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Slice;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Opens the command chat by the character that is typed.
 *
 * <p>Some keyboard layouts type '/' with a different physical key, such as Shift and colon on French AZERTY.
 */
@Mixin(Minecraft.class)
public abstract class CommandKeyMixin {
  @Inject(method = "runTick", at = @At(value = "INVOKE",
      target = "Lnet/minecraft/client/settings/KeyBinding;onTick(I)V"),
      slice = @Slice(from = @At(value = "INVOKE", target = "Lorg/lwjgl/input/Keyboard;next()Z", remap = false)))
  private void sui$typedSlash(CallbackInfo ci, @Share("typedSlash") LocalBooleanRef typed) {
    // only the branch for keyboard presses runs here, so physical bindings and held states stay unchanged
    if (Keyboard.getEventCharacter() != '/' || Keyboard.isRepeatEvent()) return;
    int key = Keyboard.getEventKey();
    if (key <= 0 || key == Keyboard.KEY_SLASH) return;
    Minecraft mc = (Minecraft) (Object) this;
    if (mc.currentScreen == null && mc.gameSettings.keyBindCommand.getKeyCode() == Keyboard.KEY_SLASH) typed.set(true);
  }

  @ModifyExpressionValue(method = "runTick", at = @At(value = "INVOKE",
      target = "Lnet/minecraft/client/settings/KeyBinding;isPressed()Z", ordinal = 0),
      slice = @Slice(from = @At(value = "FIELD",
          target = "Lnet/minecraft/client/settings/GameSettings;keyBindCommand:Lnet/minecraft/client/settings/KeyBinding;")))
  private boolean sui$commandPressed(boolean pressed, @Share("typedSlash") LocalBooleanRef typed) {
    // let vanilla consume the press, check the visibility of the chat and open its own chat screen with the slash
    return pressed || typed.get();
  }
}
