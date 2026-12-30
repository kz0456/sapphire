package dev.motionblur.mixin;

import dev.motionblur.MotionBlurSettings;
import dev.motionblur.Smoothing;
import net.minecraft.client.renderer.EntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;






@Mixin(EntityRenderer.class)
public abstract class SmoothFovMixin {
    @ModifyVariable(method = "getFOVModifier", at = @At("HEAD"), argsOnly = true, ordinal = 0, require = 0)
    private float framejob$smoothFov(float partialTicks) {
        return MotionBlurSettings.smoothFov ? Smoothing.exponentialTickDelta(partialTicks, 0.5F) : partialTicks;
    }
}
