package dev.replay.mixin.render;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.replay.render.Scene;
import dev.replay.v.TurnedView;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Turns name tags and other flat things to the camera of the picture.
 */
@Mixin(value = RenderManager.class, priority = 2000)
public abstract class RenderManagerMixin {
  @WrapMethod(method = "cacheActiveRenderInfo")
  private void replay$camera(World world, TextureManager textures, FontRenderer font, EntityLivingBase view, Entity pointed,
      GameSettings options, float partialTicks, Operation<Void> original) {
    Entity turned = TurnedView.begin(view);
    try {
      original.call(world, textures, font, view, pointed, options, partialTicks);
    } finally {
      TurnedView.end(turned);
    }
  }
}
