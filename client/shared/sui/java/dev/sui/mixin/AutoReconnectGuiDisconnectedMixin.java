package dev.sui.mixin;

import dev.sapphire.text.T;
import dev.sui.feature.Features;
import dev.sui.feature.autoreconnect.AutoReconnectModule;
import net.minecraft.client.gui.GuiDisconnected;
import net.minecraft.client.gui.GuiScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Adds the reconnect countdown to the disconnect screen. Escape stops it.
 */
@Mixin(GuiDisconnected.class)
public abstract class AutoReconnectGuiDisconnectedMixin extends GuiScreen {
  @Inject(method = "drawScreen", at = @At("TAIL"), require = 0)
  private void sui$countdown(int mouseX, int mouseY, float partialTicks, CallbackInfo ci) {
    try {
      AutoReconnectModule m = Features.get(AutoReconnectModule.class);
      if (m == null || !m.enabled()) return;
      int s = m.secondsLeft();
      String text = s >= 0 ? "§a" + T.f("Reconnecting in %ds (%d/%d)", s, m.tries() + 1, m.maxTries()) + "  §7" + T.t("Esc cancels")
          : m.tries() >= m.maxTries() ? T.t("§cGave up reconnecting") : null;
      if (text != null) this.drawCenteredString(this.fontRendererObj, text, this.width / 2, 12, 0xFFFFFF);
    } catch (Throwable ignored) { }
  }

  @Inject(method = "keyTyped", at = @At("HEAD"), require = 0)
  private void sui$cancel(char c, int key, CallbackInfo ci) {
    try {
      AutoReconnectModule m = Features.get(AutoReconnectModule.class);
      if (m != null && key == 1) m.cancel();
    } catch (Throwable ignored) { }
  }
}
