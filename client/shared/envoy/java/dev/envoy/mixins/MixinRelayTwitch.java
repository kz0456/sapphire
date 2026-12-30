package dev.envoy.mixins;

import dev.envoy.relay.RelayRules;
import net.minecraft.client.stream.TwitchStream;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(TwitchStream.class)
public abstract class MixinRelayTwitch {
    @Inject(method = "m_21389295", at = @At("HEAD"), cancellable = true, require = 1)
    private void envoy$blockBroadcastStart(CallbackInfo callback) {
        if (RelayRules.broadcastingBlocked()) callback.cancel();
    }
}
