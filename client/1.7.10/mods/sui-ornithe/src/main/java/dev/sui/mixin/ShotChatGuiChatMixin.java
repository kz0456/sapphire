package dev.sui.mixin;

import dev.sui.Sui;
import dev.sui.feature.shotchat.ShotLinks;
import net.minecraft.client.gui.GuiChat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Handles a click on a screenshot button, which arrives here as chat text.
 *
 * <p>It is answered before the text is added to the message history and before it could reach the server.
 */
@Mixin(GuiChat.class)
public abstract class ShotChatGuiChatMixin {
  @Inject(method = "submitChatMessage", at = @At("HEAD"), cancellable = true, require = 0)
  private void sui$screenshotCommand(String message, CallbackInfo ci) {
    try {
      if (!ShotLinks.isCommand(message)) return;
      ci.cancel();
      ShotLinks.run(message);
    } catch (Throwable error) {
      Sui.reportOnce("Screenshot Message Enhancer command hook", error);
    }
  }
}
