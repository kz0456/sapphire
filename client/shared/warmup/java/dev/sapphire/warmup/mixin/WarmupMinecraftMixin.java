package dev.sapphire.warmup.mixin;

import dev.sapphire.warmup.Warmup;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class WarmupMinecraftMixin {
    @Inject(method = "runTick", at = @At("HEAD"))
    private void sapphireWarmup$tick(CallbackInfo ci) { Warmup.clientTick(); }

    @Inject(method = "runGameLoop", at = @At("HEAD"))
    private void sapphireWarmup$frame(CallbackInfo ci) { Warmup.frame(); }
}
