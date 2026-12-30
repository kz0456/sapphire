package dev.envoy.mixins;

import dev.envoy.relay.RelayRules;
import net.minecraft.client.renderer.EntityRenderer;
import net.minecraft.client.settings.GameSettings;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(EntityRenderer.class)
public abstract class MixinRelayBrightness {
    @Redirect(method = "updateLightmap", at = @At(value = "FIELD",
        target = "Lnet/minecraft/client/settings/GameSettings;gammaSetting:F"), require = 1)
    private float envoy$applyServerBrightness(GameSettings settings) {
        return RelayRules.gamma(settings.gammaSetting);
    }
}
