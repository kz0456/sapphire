package dev.hcfopt.mixin;

import dev.hcfopt.net.SrvLookup;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerAddress;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Looks up the SRV record of a server through {@link SrvLookup}, which has fallbacks if Java's DNS client fails.
 */
@Mixin(ServerAddress.class)
public abstract class ServerAddressMixin {
  @Inject(method = "getServerAddress", at = @At("HEAD"), cancellable = true, require = 0)
  private static void hcfopt$lookup(String host, CallbackInfoReturnable<String[]> cir) {
    try {
      cir.setReturnValue(SrvLookup.lookup(host, Minecraft.getMinecraft().isCallingFromMinecraftThread()));
    } catch (RuntimeException unexpected) {
      // use Minecraft's own lookup instead
      org.apache.logging.log4j.LogManager.getLogger("Sapphire DNS").warn("SRV lookup for {} failed", host, unexpected);
    }
  }
}
