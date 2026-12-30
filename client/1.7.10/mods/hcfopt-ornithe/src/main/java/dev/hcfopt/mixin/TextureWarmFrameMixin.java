package dev.hcfopt.mixin;

import dev.hcfopt.ClassWarmer;
import dev.hcfopt.HcfOptMod;
import dev.hcfopt.TextureWarmer;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Registers the textures the warmer has decoded while no world is loaded, and starts the class warmer once.
 */
@Mixin(Minecraft.class)
abstract class TextureWarmFrameMixin {
    @Inject(method = "runGameLoop", at = @At("HEAD"), require = 0)
    private void hcfopt$warmTextures(CallbackInfo ci) {
        try {
            Minecraft mc = (Minecraft) (Object) this;
            if (mc.theWorld == null) ClassWarmer.start(mc.mcDataDir);
            TextureWarmer.frame(mc);
        } catch (Throwable t) {
            HcfOptMod.problemOnce("texture warmer frame", t);
        }
    }
}