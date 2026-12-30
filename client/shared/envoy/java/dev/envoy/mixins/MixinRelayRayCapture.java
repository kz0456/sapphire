package dev.envoy.mixins;

import dev.envoy.relay.RelayLink;
import net.minecraft.client.renderer.EntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityRenderer.class)
public abstract class MixinRelayRayCapture {
    @Inject(method = "getMouseOver(F)V", at = @At("RETURN"), require = 1)
    private void envoy$captureRelayAttackRay(float partialTicks, CallbackInfo callback) {
        RelayLink.get().captureAttackRay(partialTicks);
    }
}
