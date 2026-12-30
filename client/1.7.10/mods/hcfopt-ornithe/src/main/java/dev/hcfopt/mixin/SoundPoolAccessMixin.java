package dev.hcfopt.mixin;

import dev.hcfopt.SoundPreloader;
import net.minecraft.client.audio.ISoundEventAccessor;
import net.minecraft.client.audio.SoundEventAccessorComposite;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import java.util.List;

@Mixin(SoundEventAccessorComposite.class)
abstract class SoundPoolAccessMixin implements SoundPreloader.PoolAccess {
    @Shadow @Final private List soundPool;

    @Override
    @SuppressWarnings("unchecked")
    public List<ISoundEventAccessor> hcfopt$pool() {
        return soundPool;
    }
}
