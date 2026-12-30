package dev.sui.mixin;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiIngameMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Lets Confirm Disconnect run the pause menu's own button action after the player confirmed.
 */
@Mixin(GuiIngameMenu.class)
public interface LeaveGuardMenuInvoker {
  @Invoker("actionPerformed")
  void sui$press(GuiButton button);
}
