package dev.envoy.mixins;

import dev.envoy.relay.RelayRules;
import net.minecraft.client.shader.ShaderGroup;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ShaderGroup.class)
public abstract class MixinRelayShaderGroup {
    @Inject(method = "loadShaderGroup", at = @At("HEAD"), cancellable = true, require = 1)
    private void envoy$respectBuiltinShaderRule(float partialTicks, CallbackInfo callback) {
        if (RelayRules.flag("disable-shaders")) callback.cancel();
    }
}
