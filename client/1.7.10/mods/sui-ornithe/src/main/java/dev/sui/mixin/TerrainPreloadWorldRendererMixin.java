package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.sui.terrain.TerrainPreload;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.entity.EntityLivingBase;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(WorldRenderer.class)
abstract class TerrainPreloadWorldRendererMixin {
  @WrapMethod(method = "updateRenderer")
  private void sui$buildWithCachedTerrain(EntityLivingBase camera, Operation<Void> build) {
    TerrainPreload.region(() -> build.call(camera));
  }
}
