package dev.replay.mixin.render;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.replay.render.Scene;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.RendererLivingEntity;
import net.minecraft.entity.EntityLivingBase;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value = RendererLivingEntity.class, priority = 2000)
public abstract class NameTagMixin {
  @WrapMethod(method = "canRenderName(Lnet/minecraft/entity/EntityLivingBase;)Z")
  private boolean replay$shown(EntityLivingBase entity, Operation<Boolean> original) {
    if (Scene.view != null && (!Scene.view.nameTags || Scene.pose != null && entity == Minecraft.getMinecraft().thePlayer))
      return false;
    return original.call(entity);
  }
}
