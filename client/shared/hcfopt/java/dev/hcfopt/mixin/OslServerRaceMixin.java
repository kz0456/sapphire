package dev.hcfopt.mixin;

import dev.hcfopt.OslServerRace;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Remembers the server thread before this one and keeps the library's field set, see {@link OslServerRace}.
 */
@Mixin(value = MinecraftServer.class, priority = 500)
public abstract class OslServerRaceMixin {
  @Inject(method = "run", at = @At("HEAD"), require = 0, remap = false)
  private void hcfopt$running(CallbackInfo ci) {
    OslServerRace.running((MinecraftServer) (Object) this);
  }

  @Inject(method = "tick", at = @At("HEAD"), require = 0)
  private void hcfopt$keepServer(CallbackInfo ci) {
    OslServerRace.keep((MinecraftServer) (Object) this);
  }
}
