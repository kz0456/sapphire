package dev.sui.mixin;

import dev.sapphire.replay.ReplayState;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class LauncherCloseMixin {
  @Unique private static final String sui$requestName = sui$launcherRequestName();
  @Unique private long sui$lastCloseCheck = System.nanoTime();

  @Unique
  private static String sui$launcherRequestName() {
    String instance = System.getProperty("sapphire.launchInstance", "");
    try {
      if (UUID.fromString(instance).toString().equals(instance)) return "sapphire-close-" + instance + ".request";
    } catch (IllegalArgumentException ignored) {
      // a game started without the launcher never has a request file
    }
    return null;
  }

  /**
   * Checks for a request in a replay too, as a paused one runs no ticks.
   */
  @Inject(method = "runGameLoop", at = @At("HEAD"))
  private void sui$checkLauncherCloseInReplay(CallbackInfo ci) {
    if (ReplayState.active) sui$checkLauncherClose(ci);
  }

  @Inject(method = "runTick", at = @At("HEAD"))
  private void sui$checkLauncherClose(CallbackInfo ci) {
    if (sui$requestName == null) return;
    long now = System.nanoTime();
    if (now - sui$lastCloseCheck < 250_000_000L) return;
    sui$lastCloseCheck = now;
    Minecraft game = (Minecraft) (Object) this;
    Path request = game.mcDataDir.toPath().resolve(sui$requestName);
    try {
      if (Files.isRegularFile(request, LinkOption.NOFOLLOW_LINKS) && Files.deleteIfExists(request)) game.shutdown();
    } catch (IOException error) {
      dev.sui.Sui.reportOnce("launcher close request", error);
    }
  }
}
