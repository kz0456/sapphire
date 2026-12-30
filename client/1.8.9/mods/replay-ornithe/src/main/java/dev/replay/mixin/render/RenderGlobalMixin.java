package dev.replay.mixin.render;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.replay.render.Scene;
import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.MovingObjectPosition;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value = RenderGlobal.class, priority = 2000)
public abstract class RenderGlobalMixin {
  /**
   * Hides the block outline from a free camera.
   */
  @WrapMethod(method = "drawSelectionBox")
  private void replay$outline(EntityPlayer player, MovingObjectPosition hit, int pass, float partialTicks,
      Operation<Void> original) {
    if (Scene.view == null || Scene.pose == null) original.call(player, hit, pass, partialTicks);
  }

  /**
   * Skips the spectator outlines, whose buffer has the size of the window.
   */
  @WrapMethod(method = "isRenderEntityOutlines")
  private boolean replay$outlines(Operation<Boolean> original) {
    return Scene.view == null && original.call();
  }
}
