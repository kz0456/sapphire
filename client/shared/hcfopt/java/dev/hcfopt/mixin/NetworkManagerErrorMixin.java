package dev.hcfopt.mixin;

import io.netty.channel.ChannelHandlerContext;
import net.minecraft.network.NetworkManager;
import org.apache.logging.log4j.LogManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Logs why a connection failed, as the game only shows "Internal Exception".
 */
@Mixin(NetworkManager.class)
public abstract class NetworkManagerErrorMixin {
  @Inject(method = "exceptionCaught", at = @At("HEAD"), require = 0, remap = false)
  private void hcfopt$logConnectionError(ChannelHandlerContext context, Throwable error, CallbackInfo ci) {
    LogManager.getLogger("Sapphire network").info("Connection to {} failed: {}", context.channel().remoteAddress(), error.toString());
  }
}
