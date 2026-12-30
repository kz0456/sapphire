package dev.replay.mixin.render;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.replay.render.Scene;
import net.minecraft.client.particle.EffectRenderer;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value = EffectRenderer.class, priority = 2000)
public abstract class EffectRendererMixin {
  @WrapMethod(method = {"renderParticles", "renderLitParticles"})
  private void replay$particles(Entity entity, float partialTicks, Operation<Void> original) {
    if (Scene.view == null || Scene.view.particles) original.call(entity, partialTicks);
  }
}
