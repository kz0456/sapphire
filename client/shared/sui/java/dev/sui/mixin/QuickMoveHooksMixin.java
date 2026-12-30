package dev.sui.mixin;

import dev.sui.extra.Extras;
import dev.sui.input.QuickMoveScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.inventory.Slot;
import org.lwjgl.input.Mouse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GuiContainer.class)
public abstract class QuickMoveHooksMixin implements QuickMoveScreen {
  @Shadow protected abstract Slot getSlotAtPosition(int x, int y);
  @Shadow protected abstract void handleMouseClick(Slot slot, int number, int button, int mode);
  @Shadow protected boolean dragSplitting;
  @Unique private boolean sui$repeating;

  @Inject(method = "handleMouseClick", at = @At("HEAD"))
  private void sui$quickMove(Slot slot, int number, int button, int mode, CallbackInfo ci) {
    if (!sui$repeating && button == 0 && mode == 1 && !dragSplitting && slot != null && number == slot.slotNumber
        && Mouse.getEventButton() == 0 && Mouse.getEventButtonState()) {
      Extras.quickMoved(Minecraft.getMinecraft(), (GuiContainer) (Object) this, slot);
    }
  }

  @Override public void sui$repeatQuickMove() {
    GuiContainer gui = (GuiContainer) (Object) this;
    if (dragSplitting || !Mouse.isButtonDown(0)) return;
    Minecraft mc = Minecraft.getMinecraft();
    if (mc.displayWidth <= 0 || mc.displayHeight <= 0) return;
    int x = Mouse.getX() * gui.width / mc.displayWidth;
    int y = gui.height - Mouse.getY() * gui.height / mc.displayHeight - 1;
    Slot slot = getSlotAtPosition(x, y);
    if (!Extras.repeatQuickMove(mc, gui, slot)) return;
    sui$repeating = true;
    try {
      handleMouseClick(slot, slot.slotNumber, 0, 1);
    } finally {
      sui$repeating = false;
    }
  }
}
