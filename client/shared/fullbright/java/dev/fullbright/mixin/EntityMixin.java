package dev.fullbright.mixin;

import dev.fullbright.DynamicLights;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Lights entities and particles near a moving light.
 */
@Mixin(Entity.class)
public abstract class EntityMixin {
    @Shadow public double posX;
    @Shadow public double posY;
    @Shadow public double posZ;

    @Inject(method = "getBrightnessForRender", at = @At("RETURN"), cancellable = true, require = 0)
    private void fullbright$light(float partialTicks, CallbackInfoReturnable<Integer> cir) {
        int light = cir.getReturnValueI(), brighter = DynamicLights.brighten(light, posX, posY, posZ);
        if (brighter != light) cir.setReturnValue(brighter);
    }
}
