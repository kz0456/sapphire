package yt.ren.astatine.mixin.client;

import net.minecraft.client.Minecraft;
import org.lwjgl.system.Platform;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(Minecraft.class)
public abstract class PresentPacingMixin {
    // presenting already waits for the renderer. on Windows, waiting a second time can cost several milliseconds, so
    // only Sync still does
    @Redirect(method = "runGame", at = @At(value = "INVOKE", target = "Ljava/lang/Thread;yield()V",
            remap = false), require = 1)
    private void astatine$afterPresent() {
        if (Platform.get() != Platform.WINDOWS) Thread.yield();
    }
}
