package dev.sui.mixin;

import net.minecraft.client.renderer.EntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Draws the menu blur that needs no shaders between the world and the HUD.
 */
@Mixin(EntityRenderer.class)
public abstract class GuiBlurFallbackMixin {
    @Inject(method = "updateCameraAndRender", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/EntityRenderer;renderWorld(FJ)V", shift = At.Shift.AFTER), require = 0)
    private void sui$blurAfterWorld(CallbackInfo callback) {
        dev.sui.render.GuiBlur.afterWorld();
    }
}
