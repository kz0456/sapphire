package dev.envoy.mixins;

import dev.envoy.Envoy;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.EntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityRenderer.class)
public abstract class MixinEntityRenderer {
    /**
     * Draw the overlays once per frame.
     *
     * <p>{@code renderWorld} draws both pictures of 3D glasses in a loop, of which the last one is used. This runs at the
     * start of the "hand" section, as the game then clears the depth and blocks could no longer hide anything in the
     * world.
     */
    @Inject(method = "renderWorld(FJ)V", at = @At(value = "INVOKE_STRING",
        target = "Lnet/minecraft/profiler/Profiler;endStartSection(Ljava/lang/String;)V", args = "ldc=hand", shift = At.Shift.AFTER), require = 0)
    private void envoy$dispatchWorldOverlay(float frameDelta, long deadline, CallbackInfo callback) {
        if (Minecraft.getMinecraft().gameSettings.anaglyph && EntityRenderer.anaglyphField != 1) return;
        Envoy.onRenderWorld(frameDelta);
    }
}
