package dev.sui.mixin;

import dev.sui.Sui;
import dev.sui.feature.leaveguard.LeaveGuardModule;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiIngameMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Catches the leave button (ID 1) for Confirm Disconnect before vanilla sends the quit packet.
 *
 * <p>This includes Sapphire's own pause menu, which extends {@code GuiIngameMenu} and passes this ID to super.
 */
@Mixin(GuiIngameMenu.class)
public abstract class LeaveGuardGuiIngameMenuMixin extends GuiScreen {
  @Inject(method = "actionPerformed", at = @At("HEAD"), cancellable = true, require = 0)
  private void sui$leavePressed(GuiButton button, CallbackInfo ci) {
    if (button == null || button.id != LeaveGuardModule.LEAVE_ID) return;
    try {
      LeaveGuardModule module = LeaveGuardModule.active();
      if (module != null && module.holdBack(this, button, this.buttonList)) ci.cancel();
    } catch (Throwable error) {
      Sui.reportOnce("Confirm Disconnect", error);
    }
  }

  @Inject(method = "initGui", at = @At("RETURN"), require = 0)
  private void sui$menuBuilt(CallbackInfo ci) {
    try {
      LeaveGuardModule module = LeaveGuardModule.any();
      if (module != null) module.menuRebuilt(this);
    } catch (Throwable error) {
      Sui.reportOnce("Confirm Disconnect", error);
    }
  }

  @Inject(method = "updateScreen", at = @At("RETURN"), require = 0)
  private void sui$menuTick(CallbackInfo ci) {
    try {
      LeaveGuardModule module = LeaveGuardModule.any();
      if (module != null) module.menuTick(this);
    } catch (Throwable error) {
      Sui.reportOnce("Confirm Disconnect", error);
    }
  }
}
