package yt.ren.astatine.mixin.client;

import org.lwjgl.opengl.DisplayMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import pl.tomgirl.pylon.window.DisplaySdl;
import yt.ren.astatine.window.Headless;







@Mixin(value = DisplaySdl.class, remap = false)
public abstract class HeadlessDisplayMixin {
    @Shadow(remap = false)
    public abstract int getWidth();

    @Shadow(remap = false)
    public abstract int getHeight();

    @Inject(method = "setFullscreen", at = @At("HEAD"), cancellable = true, remap = false)
    private void astatine$stayWindowed(boolean fullscreen, CallbackInfo ci) {
        if (fullscreen && Headless.enabled) ci.cancel();
    }

    @Inject(method = "getDesktopDisplayMode", at = @At("HEAD"), cancellable = true, remap = false)
    private void astatine$desktopIsWindow(CallbackInfoReturnable<DisplayMode> cir) {
        if (Headless.enabled && getWidth() > 0 && getHeight() > 0) cir.setReturnValue(new DisplayMode(getWidth(), getHeight()));
    }
}
