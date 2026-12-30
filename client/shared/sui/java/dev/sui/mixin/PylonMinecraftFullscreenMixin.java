package dev.sui.mixin;

import dev.sui.Sui;
import dev.sui.config.Resolution;
import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.GameSettings;
import org.lwjgl.LWJGLException;
import org.lwjgl.opengl.Display;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class PylonMinecraftFullscreenMixin {
  @Shadow private boolean fullscreen;
  @Shadow public GameSettings gameSettings;

  // use vanilla's path for saved fullscreen after the window and framebuffer exist. the early branch for --fullscreen
  // skips the client initializer of 1.7.10 and reads a window that does not exist yet on 1.8.9
  @Inject(method = "startGame", at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD,
      target = "Lnet/minecraft/client/Minecraft;gameSettings:Lnet/minecraft/client/settings/GameSettings;",
      shift = At.Shift.AFTER), require = 1)
  private void sui$deferStartupFullscreen(CallbackInfo ci) {
    if (!fullscreen) return;
    fullscreen = false;
    gameSettings.fullScreen = true;
  }

  @Inject(method = "toggleFullscreen", at = @At("HEAD"), cancellable = true)
  private void sui$togglePylonFullscreen(CallbackInfo ci) {
    if (!Resolution.supported()) return;
    ci.cancel();
    try {
      // Display.setDisplayMode overwrites the window size Pylon saved, so let SDL switch first
      Resolution.setFullscreen(!fullscreen);
      fullscreen = Display.isFullscreen();
      gameSettings.fullScreen = fullscreen;
      ((MinecraftResizeInvoker) this).sui$resize(Math.max(1, Display.getWidth()), Math.max(1, Display.getHeight()));
      Display.setVSyncEnabled(gameSettings.enableVsync);
    } catch (LWJGLException | RuntimeException error) {
      Sui.reportOnce("fullscreen window", error);
    }
  }
}
