package dev.hcfopt.mixin;

import dev.hcfopt.FastUuid;
import dev.hcfopt.HcfOptMod;
import dev.hcfopt.SoundPreloader;
import net.minecraft.client.audio.SoundHandler;
import net.minecraft.client.audio.SoundManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Decodes sounds before they are first played (see {@link SoundPreloader}) and names channels without SecureRandom.
 */
@Mixin(SoundManager.class)
abstract class SoundManagerPreloadMixin implements SoundPreloader.Loaded {
    @Shadow private boolean loaded;
    @Shadow @Final private SoundHandler sndHandler;

    @Override
    public boolean hcfopt$loaded() {
        return loaded;
    }

    @Redirect(method = "playSound", at = @At(value = "INVOKE", target = "Ljava/util/UUID;randomUUID()Ljava/util/UUID;"), require = 0)
    private UUID hcfopt$channelName() {
        return FastUuid.random();
    }

    @Inject(method = "updateAllSounds", at = @At("HEAD"), require = 0)
    private void hcfopt$preload(CallbackInfo ci) {
        if (!loaded) return;
        try {
            if (!SoundPreloader.wanted((SoundManager) (Object) this)) return;
            List<Object> events = new ArrayList<Object>();
            SoundHandlerAccess handler = (SoundHandlerAccess) sndHandler;
            for (Object key : handler.hcfopt$registry().getKeys()) {
                events.add(handler.hcfopt$registry().getObject(key));
            }
            SoundPreloader.start((SoundManager) (Object) this, events);
        } catch (Throwable t) {
            HcfOptMod.problemOnce("sound preloader start", t);
        }
    }
}