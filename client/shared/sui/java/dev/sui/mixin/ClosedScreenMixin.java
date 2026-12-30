package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.sui.input.ScreenClose;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Mouse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Stops a screen from reading keys and clicks once one of them has closed it.
 *
 * <p>Vanilla continues until the end of the tick's input, so a hotbar key right after closing the inventory would move an
 * item. The rest goes to the game instead, in the same tick.
 */
@Mixin(GuiScreen.class)
public abstract class ClosedScreenMixin {
  @Unique private GuiScreen sui$reading;

  @Inject(method = "handleInput", at = @At("HEAD"), require = 1)
  private void sui$startReading(CallbackInfo ci) {
    sui$reading = Minecraft.getMinecraft().currentScreen;
  }

  @WrapOperation(method = "handleInput", at = @At(value = "INVOKE", remap = false,
      target = "Lorg/lwjgl/input/Mouse;next()Z"), require = 1)
  private boolean sui$nextClick(Operation<Boolean> original) {
    boolean next = Minecraft.getMinecraft().currentScreen == sui$reading && original.call();
    ScreenClose.reading(next && Mouse.getEventButton() == 0 && Mouse.getEventButtonState() ? ScreenClose.CLICK : ScreenClose.OTHER);
    return next;
  }

  @WrapOperation(method = "handleInput", at = @At(value = "INVOKE", remap = false,
      target = "Lorg/lwjgl/input/Keyboard;next()Z"), require = 1)
  private boolean sui$nextKey(Operation<Boolean> original) {
    boolean next = Minecraft.getMinecraft().currentScreen == sui$reading && original.call();
    ScreenClose.reading(next ? ScreenClose.KEY : ScreenClose.OTHER);
    return next;
  }
}
