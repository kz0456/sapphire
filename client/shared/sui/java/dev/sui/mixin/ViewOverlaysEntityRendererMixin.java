package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import dev.sui.Sui;
import dev.sui.config.GlobalOptions;
import dev.sui.feature.viewoverlays.ViewOverlaysModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.EntityRenderer;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemMap;
import net.minecraft.item.ItemStack;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Changes the camera and hand in first person.
 */
@Mixin(EntityRenderer.class)
public abstract class ViewOverlaysEntityRendererMixin {
  // vanilla checks View bobbing first. only skip the movement of the world, never the animation of the hand
  @WrapWithCondition(method = "setupCameraTransform",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/EntityRenderer;setupViewBobbing(F)V"))
  private boolean sui$steadyViewBob(EntityRenderer self, float partialTicks) {
    try {
      return !GlobalOptions.minimalViewBobbing;
    } catch (Throwable error) {
      Sui.reportOnce("camera bob", error);
      return true;
    }
  }

  @WrapWithCondition(method = "renderHand",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/EntityRenderer;setupViewBobbing(F)V"))
  private boolean sui$steadyHandBob(EntityRenderer self, float partialTicks) {
    try {
      ViewOverlaysModule overlay = ViewOverlaysModule.active();
      if (overlay != null && overlay.noMapBobbing()) {
        EntityPlayer player = Minecraft.getMinecraft().thePlayer;
        ItemStack held = player == null ? null : player.getHeldItem();
        if (held != null && held.getItem() instanceof ItemMap) return false;
      }
      return true;
    } catch (Throwable error) {
      Sui.reportOnce("hand bob", error);
      return true;
    }
  }

  @ModifyExpressionValue(method = "renderHand",
      at = @At(value = "FIELD", target = "Lnet/minecraft/client/settings/GameSettings;hideGUI:Z", opcode = Opcodes.GETFIELD),
      require = 0)
  private boolean sui$handIgnoresF1(boolean hidden) {
    try {
      ViewOverlaysModule module = ViewOverlaysModule.active();
      return module == null ? hidden : module.handPassSeesHiddenHud(hidden);
    } catch (Throwable error) {
      Sui.reportOnce("Overlay Tweaks hand", error);
      return hidden;
    }
  }
}
