package dev.sui.mixin;

import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.Display;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Reads the mouse and keyboard again after the wait of the frame rate limit.
 *
 * <p>The game reads them before it, so a click or movement during the wait would miss the tick and frame that follow.
 */
@Mixin(Minecraft.class)
public abstract class FreshInputMixin {
  @Shadow public int displayWidth;
  @Shadow public int displayHeight;
  @Shadow private boolean fullscreen;
  @Shadow public abstract boolean isFramerateLimitBelowMax();

  @Inject(method = "runGameLoop", at = @At("TAIL"), require = 1)
  private void sui$freshInput(CallbackInfo ci) {
    // there is no wait without a limit, and the game has just read them
    if (!Display.isCreated() || !isFramerateLimitBelowMax()) return;
    Display.processMessages();
    // the next read forgets a resize, so apply it now like the game does after its own
    if (fullscreen || !Display.wasResized()) return;
    int width = Math.max(1, Display.getWidth()), height = Math.max(1, Display.getHeight());
    if (width == displayWidth && height == displayHeight) return;
    displayWidth = width;
    displayHeight = height;
    ((MinecraftResizeInvoker) this).sui$resize(width, height);
  }
}
