package dev.sui.mixin;

import dev.sui.Sui;
import dev.sui.feature.lookaround.LookAroundModule;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.network.play.server.S3FPacketCustomPayload;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Handles a server's "freelook:disable" plugin message.
 *
 * <p>1.7.10 handles packets on the main thread.
 */
@Mixin(NetHandlerPlayClient.class)
public abstract class LookAroundNetHandlerMixin {
  @Inject(method = "handleCustomPayload", at = @At("HEAD"), require = 0)
  private void sui$lookAroundServerSwitch(S3FPacketCustomPayload packet, CallbackInfo ci) {
    LookAroundModule look = LookAroundModule.instance();
    if (look == null) return;
    try {
      // the channel getter has no readable name in this version's mappings
      look.serverMessage(packet.m_45175726());
    } catch (Throwable error) {
      Sui.reportOnce("freelook server message", error);
    }
  }
}
