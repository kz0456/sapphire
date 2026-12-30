package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.sui.extra.Extras;
import dev.sui.input.QuickMoveScreen;
import dev.sui.input.ScreenClose;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.settings.KeyBinding;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class ClickHooksMixin {
  @Inject(method = "runGameLoop", at = @At("HEAD"))
  private void sui$clickFrame(CallbackInfo ci) { Extras.frame(); }

  @Shadow private int leftClickCounter;

  @Inject(method = "runTick", at = @At("HEAD"))
  private void sui$clickTick(CallbackInfo ci) {
    // closing a screen blocks attacks until the left button is up, see setIngameFocus
    if (Extras.tick((Minecraft) (Object) this)) leftClickCounter = 0;
  }

  @Inject(method = "displayGuiScreen", at = @At("HEAD"))
  private void sui$releaseClicks(GuiScreen next, CallbackInfo ci) {
    if (next == null && ((Minecraft) (Object) this).currentScreen != null) ScreenClose.closed();
    Extras.release();
  }

  // vanilla discards attacks while an item is used, so remember real presses here without adding any
  @WrapOperation(method = "runTick", at = @At(value = "INVOKE",
      target = "Lnet/minecraft/client/settings/KeyBinding;isPressed()Z", ordinal = 7), require = 1)
  private boolean sui$heldDuringUse(KeyBinding key, Operation<Boolean> original) {
    boolean pressed = original.call(key);
    Minecraft mc = (Minecraft) (Object) this;
    if (pressed && key == mc.gameSettings.keyBindAttack) Extras.attack(mc, true);
    return pressed;
  }

  // only the later attack loop can request a repeat
  @WrapOperation(method = "runTick", at = @At(value = "INVOKE",
      target = "Lnet/minecraft/client/settings/KeyBinding;isPressed()Z", ordinal = 10), require = 1)
  private boolean sui$repeatAttack(KeyBinding key, Operation<Boolean> original) {
    boolean pressed = original.call(key);
    Minecraft mc = (Minecraft) (Object) this;
    return key == mc.gameSettings.keyBindAttack ? Extras.attack(mc, pressed) : pressed;
  }

  // run after queued button events, including releases, and before the current screen is updated
  @Inject(method = "runTick", at = @At(value = "INVOKE",
      target = "Lnet/minecraft/client/gui/GuiScreen;updateScreen()V"), require = 1)
  private void sui$moveItems(CallbackInfo ci) {
    Object gui = ((Minecraft) (Object) this).currentScreen;
    if (gui instanceof QuickMoveScreen) ((QuickMoveScreen) gui).sui$repeatQuickMove();
  }
}
