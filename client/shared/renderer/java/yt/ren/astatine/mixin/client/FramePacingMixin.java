package yt.ren.astatine.mixin.client;

import org.lwjgl.opengl.Sync;
import org.lwjgl.sdl.SDLTimer;
import org.lwjgl.system.Platform;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Paces short frame intervals on Windows with SDL's high-resolution timer.
 */
@Mixin(value = Sync.class, remap = false)
public abstract class FramePacingMixin {
    @Unique private static long astatine$deadline;
    @Unique private static int astatine$rate;

    @Inject(method = "sync(I)V", at = @At("HEAD"), cancellable = true, require = 0)
    private static void astatine$sync(int fps, CallbackInfo ci) {
        if (fps < 60 || fps > 1000 || Platform.get() != Platform.WINDOWS) {
            astatine$rate = 0;
            return;
        }
        long period = 1_000_000_000L / fps;
        long now = System.nanoTime();
        long target = astatine$rate == fps ? astatine$deadline : now;
        // SDL can wait slightly too long on Windows, so yield during the short rest of the interval as Pylon does
        long wait = target - now - 720_000L;
        if (wait > 0) SDLTimer.SDL_DelayNS(wait);
        while ((now = System.nanoTime()) - target < 0) Thread.yield();
        // keep an even pace through small delays, but start anew after a long frame or a new limit so that no burst of
        // frames follows
        astatine$deadline = (now - target > period / 2 ? now : target) + period;
        astatine$rate = fps;
        ci.cancel();
    }
}
