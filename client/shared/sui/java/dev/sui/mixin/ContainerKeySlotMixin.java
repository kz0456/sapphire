package dev.sui.mixin;

import dev.sui.input.CursorTrail;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.inventory.Slot;
import org.lwjgl.input.Keyboard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Applies keys in inventories to the slot the mouse was over when they were pressed.
 *
 * <p>The game uses the one it is over at the next tick, up to 50 ms later. If there was no slot at the time, the later one
 * is used.
 */
@Mixin(GuiContainer.class)
public abstract class ContainerKeySlotMixin extends GuiScreen {
  @Shadow private Slot theSlot;
  @Shadow protected abstract Slot getSlotAtPosition(int x, int y);

  /**
   * Forgets the position when a screen opens, as the cursor is put in the middle without having moved there.
   */
  @Inject(method = "initGui", at = @At("HEAD"), require = 1)
  private void sui$opened(CallbackInfo ci) {
    CursorTrail.clear();
  }

  @Inject(method = "keyTyped", at = @At("HEAD"), require = 1)
  private void sui$slotAtPress(char typed, int key, CallbackInfo ci) {
    Minecraft mc = Minecraft.getMinecraft();
    if (key != Keyboard.getEventKey() || !Keyboard.getEventKeyState() || mc.displayWidth <= 0 || mc.displayHeight <= 0) return;
    int at = CursorTrail.at(Keyboard.getEventNanoseconds());
    if (at < 0) return;
    Slot slot = getSlotAtPosition(CursorTrail.x(at) * width / mc.displayWidth, height - CursorTrail.y(at) * height / mc.displayHeight - 1);
    if (slot != null) theSlot = slot;
  }
}
