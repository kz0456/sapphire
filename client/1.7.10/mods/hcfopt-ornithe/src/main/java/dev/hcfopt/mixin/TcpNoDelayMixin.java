package dev.hcfopt.mixin;

import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOption;
import net.minecraft.network.NetworkManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Sets TCP_NODELAY on the server connection, as Minecraft does from 1.8.1 on.
 *
 * <p>Without it Windows may hold back small outgoing packets (clicks, hits, movement) to send them together with the next
 * ones. The in-memory connection of a single-player world has no such option.
 */
@Mixin(NetworkManager.class)
public abstract class TcpNoDelayMixin {
  @Unique private static boolean hcfopt$logged;

  @Inject(method = "channelActive", at = @At("RETURN"), require = 0, remap = false)
  private void hcfopt$noDelay(ChannelHandlerContext context, CallbackInfo ci) {
    try {
      if (context.channel().config().setOption(ChannelOption.TCP_NODELAY, Boolean.TRUE) && !hcfopt$logged) {
        hcfopt$logged = true;
        org.apache.logging.log4j.LogManager.getLogger("hcfopt").info("TCP_NODELAY on for the server connection");
      }
    } catch (Throwable unsupported) {
      // a channel without TCP options
    }
  }
}
