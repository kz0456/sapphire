package dev.replay.mixin.play;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.replay.play.PlayHooks;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.renderer.EntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Skips drawing the replay world behind the screen, which shows its picture.
 */
@Mixin(value = EntityRenderer.class, priority = 2000)
public abstract class EntityRendererMixin {
  @ModifyExpressionValue(method = "updateCameraAndRender", at = @At(value = "FIELD",
      target = "Lnet/minecraft/client/Minecraft;theWorld:Lnet/minecraft/client/multiplayer/WorldClient;"))
  private WorldClient play$noWorld(WorldClient world) {
    return PlayHooks.uiPass ? null : world;
  }
}
