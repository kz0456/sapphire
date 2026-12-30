package dev.sui.mixin;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiOptions;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.resources.I18n;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Removes "Broadcast Settings..." from the options, as Twitch broadcasting no longer exists.
 *
 * <p>A lone button above it takes its place. Otherwise, the buttons below it in the same column move up a row, and the one
 * left without a partner spans both columns.
 */
@Mixin(GuiOptions.class)
public abstract class NoBroadcastOptionsMixin extends GuiScreen {
  @Inject(method = "initGui", at = @At("RETURN"), require = 0)
  private void sui$dropBroadcast(CallbackInfo ci) {
    String label = I18n.format("options.stream");
    GuiButton gone = null;

    for (Object o : buttonList)
      if (label.equals(((GuiButton) o).displayString)) gone = (GuiButton) o;
    if (gone == null) return;
    buttonList.remove(gone);
    int left = width / 2 - 155, right = width / 2 + 5;

    // 1.7.10 has Super Secret Settings alone on a row above, which takes the free place and keeps the grid whole
    for (Object o : buttonList) {
      GuiButton b = (GuiButton) o;
      if (b.xPosition == gone.xPosition && b.yPosition < gone.yPosition && !paired(b, left, right)) {
        b.yPosition = gone.yPosition;
        return;
      }
    }
    for (Object o : buttonList) {
      GuiButton b = (GuiButton) o;
      if (b.xPosition == gone.xPosition && b.yPosition > gone.yPosition) b.yPosition -= 24;
    }
    for (int i = 0; i < buttonList.size(); i++) {
      GuiButton b = (GuiButton) buttonList.get(i);
      if (b.yPosition < gone.yPosition || b.xPosition != left && b.xPosition != right || paired(b, left, right)) continue;
      GuiButton wide = new GuiButton(b.id, left, b.yPosition, 310, 20, b.displayString);
      wide.enabled = b.enabled;
      buttonList.set(i, wide);
    }
  }

  private boolean paired(GuiButton b, int left, int right) {
    int other = b.xPosition == left ? right : left;

    for (Object o : buttonList) {
      GuiButton c = (GuiButton) o;
      if (c != b && c.xPosition == other && c.yPosition == b.yPosition) return true;
    }
    return false;
  }
}
