package dev.replay.mixin.host;

import dev.replay.engine.EngineImpl;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
  @Inject(method = "runGameLoop", at = @At("HEAD"))
  private void replay$loop(CallbackInfo ci) {
    EngineImpl.loop();
  }

  @Inject(method = "shutdownMinecraftApplet", at = @At("HEAD"))
  private void replay$shutdown(CallbackInfo ci) {
    EngineImpl.shutdown();
  }
}
