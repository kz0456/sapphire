package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.VertexBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Hides vanilla's dark lower dome and the black walls under the horizon, which would cover the lower half of a resource
 * pack's custom sky.
 *
 * <p>Draw calls are wrapped and never removed, so hooks that count them still match.
 */
@Mixin(RenderGlobal.class)
public abstract class CustomSkyRenderGlobalMixin {
  @Shadow private int glSkyList2;
  @Shadow private VertexBuffer sky2VBO;

  /**
   * Skips only the display list of the lower dome.
   */
  @WrapWithCondition(method = "renderSky(FI)V",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GlStateManager;callList(I)V"), require = 0)
  private boolean sui$skyLowerList(int list) {
    return list != glSkyList2 || !sui$customSky();
  }

  /**
   * Skips only the buffer of the lower dome, with "Use VBOs" on.
   */
  @WrapWithCondition(method = "renderSky(FI)V",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/vertex/VertexBuffer;drawArrays(I)V"), require = 0)
  private boolean sui$skyLowerBuffer(VertexBuffer buffer, int mode) {
    return buffer == null || buffer != sky2VBO || !sui$customSky();
  }

  /**
   * Skips the black box around the camera when the eyes are under the horizon, which is the fourth draw of renderSky.
   */
  @WrapOperation(method = "renderSky(FI)V",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/Tessellator;draw()V", ordinal = 3), require = 0)
  private void sui$skyWalls(Tessellator tessellator, Operation<Void> original) {
    if (!sui$customSky()) {
      original.call(tessellator);
      return;
    }
    tessellator.getWorldRenderer().finishDrawing();
    tessellator.getWorldRenderer().reset();
  }

  private static java.lang.reflect.Method sui$customSkyActive;
  private static boolean sui$customSkyMissing;

  private static boolean sui$customSky() {
    if (sui$customSkyMissing) return false;
    try {
      if (sui$customSkyActive == null) sui$customSkyActive = Class.forName("dev.customsky.CustomSky").getMethod("active");
      return Boolean.TRUE.equals(sui$customSkyActive.invoke(null));
    } catch (Throwable missing) {
      sui$customSkyMissing = true;
      return false;
    }
  }
}
