package dev.motionblur.mixin;

import dev.motionblur.HandBlur;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.EntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Draws the first-person hand into its own layer, which gives it its own motion blur (see {@link HandBlur}).
 */
@Mixin(EntityRenderer.class)
public abstract class HandBlurMixin {
    @Inject(method = "renderHand", at = @At("HEAD"), require = 0)
    private void motionblur$handLayer(float partialTicks, int pass, CallbackInfo ci) {
        if (!HandBlur.wanted()) return;
        Minecraft mc = Minecraft.getMinecraft();
        HandBlur.beginHand(mc.displayWidth, mc.displayHeight);
    }

    @Inject(method = "renderHand", at = @At("RETURN"), require = 0)
    private void motionblur$handLayerDone(float partialTicks, int pass, CallbackInfo ci) {
        HandBlur.endHand();
    }

    /**
     * Closes the layer where renderHand returns to its caller.
     *
     * <p>Another mod may cancel renderHand after the layer was bound, in which case its RETURN hook never runs. Does
     * nothing when the layer is already closed.
     */
    @Inject(method = "renderWorldPass", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/EntityRenderer;renderHand(FI)V", shift = At.Shift.AFTER), require = 0)
    private void motionblur$handLayerClosed(int pass, float partialTicks, long finishTimeNano, CallbackInfo ci) {
        HandBlur.endHand();
    }
}
