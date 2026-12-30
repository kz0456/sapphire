package dev.hcfopt.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.network.OldServerPinger;
import org.apache.logging.log4j.LogManager;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Logs why pinging a server failed, as the list only shows "Can't connect to server".
 */
@Mixin(OldServerPinger.class)
public abstract class OldServerPingerMixin {
  @WrapMethod(method = "ping")
  private void hcfopt$logPingFailure(ServerData server, Operation<Void> original) {
    try {
      original.call(server);
    } catch (Throwable error) {
      LogManager.getLogger("Sapphire network").info("Ping of {} failed: {}", server.serverIP, error.toString());
      throw error;
    }
  }
}
