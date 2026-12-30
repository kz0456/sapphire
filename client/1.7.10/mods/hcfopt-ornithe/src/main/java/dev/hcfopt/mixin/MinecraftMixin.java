package dev.hcfopt.mixin;

import dev.hcfopt.HcfOptHooks;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
abstract class MinecraftMixin {

    @Inject(method = "runTick", at = @At("HEAD"), require = 0)
    private void hcfopt$tickStart(CallbackInfo ci) {
        HcfOptHooks.onTickStart();
    }

    @Inject(method = "runGameLoop", at = @At("HEAD"), require = 0)
    private void hcfopt$frameStart(CallbackInfo ci) {
        HcfOptHooks.onFrameStart();
    }
}
