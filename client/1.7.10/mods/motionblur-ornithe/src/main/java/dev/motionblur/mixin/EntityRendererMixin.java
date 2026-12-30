package dev.motionblur.mixin;

import dev.motionblur.BlurRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.EntityRenderer;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Slice;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityRenderer.class)
public abstract class EntityRendererMixin {
    @Inject(method = "renderWorld", at = @At("HEAD"), require = 0)
    private void motionblur$worldStarts(float partialTicks, long finishTimeNano, CallbackInfo ci) {
        BlurRenderer.worldStarts(Minecraft.getMinecraft());
    }

    @Inject(method = "setupCameraTransform", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/EntityRenderer;orientCamera(F)V"), require = 0)
    private void motionblur$beforeLook(float partialTicks, int pass, CallbackInfo ci) {
        BlurRenderer.beforeLook();
    }

    @Inject(method = "setupCameraTransform", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/EntityRenderer;orientCamera(F)V", shift = At.Shift.AFTER), require = 0)
    private void motionblur$afterLook(float partialTicks, int pass, CallbackInfo ci) {
        BlurRenderer.afterLook(Minecraft.getMinecraft().renderViewEntity, partialTicks);
    }

    /**
     * The check whether to draw the hand.
     *
     * <p>This is after everything other mods draw into the world at the start of the "hand" section, and before the game
     * clears the world's depth.
     */
    @Inject(method = "renderWorld", at = @At(value = "FIELD",
        target = "Lnet/minecraft/client/renderer/EntityRenderer;cameraZoom:D", opcode = Opcodes.GETFIELD),
        slice = @Slice(from = @At(value = "CONSTANT", args = "stringValue=hand")), require = 0)
    private void motionblur$beforeHand(float partialTicks, long finishTimeNano, CallbackInfo ci) {
        BlurRenderer.beforeHand(Minecraft.getMinecraft());
    }

    @Inject(
        method = "updateCameraAndRender",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/profiler/Profiler;endStartSection(Ljava/lang/String;)V",
            shift = At.Shift.BEFORE
        ),
        require = 0
    )
    private void motionblur$afterWorldBeforeGui(float partialTicks, CallbackInfo ci) {
        BlurRenderer.render(Minecraft.getMinecraft());
    }
}
