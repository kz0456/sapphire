package dev.sui.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Makes keys bound to a mouse button work in inventories like keyboard keys do.
 *
 * <p>The hotbar keys swap the item under the cursor, the drop key drops it and the inventory key closes the screen.
 * Vanilla only checks these on keyboard presses. Pick block on a mouse button is left to vanilla.
 */
@Mixin(GuiContainer.class)
public abstract class ContainerMouseKeysMixin {
  @Shadow private Slot theSlot;
  @Shadow protected abstract Slot getSlotAtPosition(int x, int y);
  @Shadow protected abstract boolean checkHotbarKeys(int keyCode);
  @Shadow protected abstract void handleMouseClick(Slot slot, int number, int button, int mode);

  @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
  private void sui$mouseKeys(int x, int y, int button, CallbackInfo ci) {
    if (button < 2) return;
    Minecraft mc = Minecraft.getMinecraft();
    if (mc.thePlayer == null) return;
    GameSettings settings = mc.gameSettings;
    int code = button - 100;
    if (code == settings.keyBindPickBlock.getKeyCode()) return;
    if (code == settings.keyBindInventory.getKeyCode()) {
      mc.thePlayer.closeScreen();
      ci.cancel();
      return;
    }
    // use where the button was pressed rather than where the mouse is by now
    Slot pressed = getSlotAtPosition(x, y);
    if (pressed != null) theSlot = pressed;
    if (checkHotbarKeys(code)) {
      ci.cancel();
      return;
    }
    if (code == settings.keyBindDrop.getKeyCode() && theSlot != null && theSlot.getHasStack()) {
      handleMouseClick(theSlot, theSlot.slotNumber, GuiScreen.isCtrlKeyDown() ? 1 : 0, 4);
      ci.cancel();
    }
  }
}
