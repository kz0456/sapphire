package dev.sui.mixin;

import dev.sui.Sui;
import dev.sui.feature.shotchat.ShotLinks;
import net.minecraft.client.entity.EntityClientPlayerMP;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Stops the hidden screenshot command from ever being sent to the server.
 */
@Mixin(EntityClientPlayerMP.class)
public abstract class ShotChatEntityClientPlayerMPMixin {
  @Inject(method = "sendChatMessage", at = @At("HEAD"), cancellable = true, require = 0)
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
