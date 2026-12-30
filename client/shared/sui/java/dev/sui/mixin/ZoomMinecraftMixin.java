package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.sui.Sui;
import dev.sui.feature.zoom.ZoomModule;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Keeps a notch of the wheel used by Zoom from reaching the hotbar or the spectator menu.
 */
@Mixin(Minecraft.class)
public abstract class ZoomMinecraftMixin {
  @ModifyExpressionValue(method = "runTick",
      at = @At(value = "INVOKE", target = "Lorg/lwjgl/input/Mouse;getEventDWheel()I", remap = false), require = 0)
  private int sui$zoomWheel(int delta) {
    if (delta == 0) return 0;
    ZoomModule zoom = ZoomModule.instance();
    if (zoom == null) return delta;
    try {
      return zoom.takeWheel(delta) ? 0 : delta;
    } catch (Throwable error) {
      Sui.reportOnce("zoom wheel", error);
      return delta;
    }
  }
}
