package dev.replay.mixin.render;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.replay.render.Scene;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.RenderPlayer;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Hides the own head from a camera inside it.
 */
@Mixin(value = RenderPlayer.class, priority = 2000)
public abstract class RenderPlayerMixin {
  /**
   * Hides the head for one draw.
   *
   * <p>The own player's position is that of the eyes in this version.
   */
  @WrapMethod(method = "doRender(Lnet/minecraft/client/entity/AbstractClientPlayer;DDDFF)V")
  private void replay$head(AbstractClientPlayer player, double x, double y, double z, float yaw, float partialTicks, Operation<Void> original) {
    if (player != Minecraft.getMinecraft().thePlayer || !Scene.insideHead(x, y, z))
      original.call(player, x, y, z, yaw, partialTicks);
  }
}
