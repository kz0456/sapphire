package dev.sui.mixin;

import dev.sui.config.PylonFullscreen;
import dev.sui.config.Resolution;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Reports the size chosen in Resolution to the game in borderless fullscreen.
 *
 * <p>Pylon maps the mouse from the real window to that size, so menus line up. The Vulkan renderer stretches the picture
 * over the real window, as its swapchain gets the real size from SDL. Exclusive fullscreen and a normal window are not
 * affected.
 */
@Pseudo
@Mixin(targets = "pl.tomgirl.pylon.window.DisplaySdl", remap = false)
public abstract class PylonDisplayMixin {
  @Shadow(remap = false) private boolean fullscreen;
  @Shadow(remap = false) public abstract boolean isCreated();
  @Shadow(remap = false) public abstract long getHandle();
  @Shadow(remap = false) public abstract boolean isFullscreen();
  @Shadow(remap = false) public abstract boolean isExclusiveFullscreen();
  @Shadow(remap = false) private void resizeCallback(long window, int width, int height) { throw new AssertionError(); }
  @Shadow(remap = false) private void onFramebufferResize(long window, int width, int height) { throw new AssertionError(); }
  @Unique private PylonFullscreen.Placement sui$windowedPlacement;

  @Inject(method = "setFullscreen", at = @At("HEAD"), require = 1, remap = false)
  private void sui$settleWindowPosition(boolean enable, CallbackInfo ci) {
    // moving the window can still be pending when SDL is asked to choose a monitor for fullscreen
    if (enable && sui$windowedPlacement == null && isCreated() && !isFullscreen())
      sui$windowedPlacement = PylonFullscreen.capturePlacement(getHandle());
    if (!enable && isCreated()) PylonFullscreen.leaveExclusive(getHandle());
  }

  @Inject(method = "setFullscreen", at = @At("RETURN"), require = 1, remap = false)
  private void sui$readFullscreenSize(boolean enable, CallbackInfo ci) {
    if (!isCreated()) return;
    long window = getHandle();
    // a rejected exclusive mode can also leave the game in a window before the desktop mode is tried
    PylonFullscreen.State state = PylonFullscreen.read(window, sui$windowedPlacement);
    if (state == null) return;
    if (!state.fullscreen) sui$windowedPlacement = null;
    // Minecraft uses these values before the next event poll of SDL
    fullscreen = state.fullscreen;
    resizeCallback(window, state.width, state.height);
    onFramebufferResize(window, state.framebufferWidth, state.framebufferHeight);
  }

  private boolean sui$scaled() {
    return Resolution.borderlessWidth > 0 && isFullscreen() && !isExclusiveFullscreen();
  }

  @Inject(method = "getWidth", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
  private void sui$width(CallbackInfoReturnable<Integer> cir) {
    if (sui$scaled()) cir.setReturnValue(Resolution.borderlessWidth);
  }

  @Inject(method = "getHeight", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
  private void sui$height(CallbackInfoReturnable<Integer> cir) {
    if (sui$scaled()) cir.setReturnValue(Resolution.borderlessHeight);
  }

  @Inject(method = "getDisplayMode", at = @At("RETURN"), cancellable = true, require = 0, remap = false)
  private void sui$mode(CallbackInfoReturnable<org.lwjgl.opengl.DisplayMode> cir) {
    // the game only reads the size from it when entering fullscreen
    if (sui$scaled()) cir.setReturnValue(new org.lwjgl.opengl.DisplayMode(Resolution.borderlessWidth, Resolution.borderlessHeight));
  }
}
