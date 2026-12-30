package dev.sapphire.warmup.mixin;

import dev.sapphire.warmup.WarmupScene;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MinecraftServer.class)
public abstract class WarmupServerMixin {
    @Inject(method = "tick", at = @At("HEAD"))
    private void sapphireWarmup$tick(CallbackInfo ci) { WarmupScene.serverTick((MinecraftServer) (Object) this); }
}
