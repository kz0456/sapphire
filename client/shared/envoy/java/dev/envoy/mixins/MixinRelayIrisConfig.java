package dev.envoy.mixins;

import dev.envoy.relay.RelayRules;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "net.irisshaders.iris.config.IrisConfig", remap = false)
public abstract class MixinRelayIrisConfig {
    @Inject(method = "areShadersEnabled", at = @At("RETURN"), cancellable = true, require = 1, remap = false)
    private void envoy$respectShaderRule(CallbackInfoReturnable<Boolean> result) {
        if (RelayRules.flag("disable-shaders")) result.setReturnValue(false);
    }
}
