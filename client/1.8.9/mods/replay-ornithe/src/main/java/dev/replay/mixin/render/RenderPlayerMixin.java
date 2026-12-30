package dev.replay.mixin.render;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.replay.render.Scene;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.RenderPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Shows the own player to a free camera like any other.
 */
@Mixin(value = RenderPlayer.class, priority = 2000)
public abstract class RenderPlayerMixin {
  @WrapOperation(
      method = "doRender(Lnet/minecraft/client/entity/AbstractClientPlayer;DDDFF)V",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/entity/AbstractClientPlayer;isUser()Z"))
  private boolean replay$ownPlayer(AbstractClientPlayer player, Operation<Boolean> original) {
    return (Scene.view == null || Scene.pose == null) && original.call(player);
  }

  @WrapMethod(method = "doRender(Lnet/minecraft/client/entity/AbstractClientPlayer;DDDFF)V")
  private void replay$head(AbstractClientPlayer player, double x, double y, double z, float yaw, float partialTicks, Operation<Void> original) {
    if (player != Minecraft.getMinecraft().thePlayer || !Scene.insideHead(x, y + player.getEyeHeight(), z))
      original.call(player, x, y, z, yaw, partialTicks);
  }
}
