package dev.replay.mixin.record;

import dev.replay.record.RecordHooks;
import net.minecraft.client.network.NetHandlerLoginClient;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.login.server.S02PacketLoginSuccess;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(NetHandlerLoginClient.class)
public abstract class LoginMixin {
  @Shadow @Final private NetworkManager networkManager;

  @Inject(method = "handleLoginSuccess", at = @At("HEAD"))
  private void record$connected(S02PacketLoginSuccess packet, CallbackInfo ci) {
    RecordHooks.connected(((ChannelReader) this.networkManager).record$channel());
  }
}
