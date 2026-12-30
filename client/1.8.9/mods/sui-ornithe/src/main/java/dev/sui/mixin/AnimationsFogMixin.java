package dev.sui.mixin;

import dev.sui.config.GlobalOptions;
import dev.sui.feature.viewoverlays.ViewOverlaysModule;
import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.client.renderer.EntityRenderer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.potion.Potion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Clears the distance fog and the fog inside water and lava.
 *
 * <p>Blindness is a game mechanic, so its fog is left alone.
 */
@Mixin(EntityRenderer.class)
public abstract class AnimationsFogMixin {
  @Shadow private float farPlaneDistance;
  @Shadow private boolean cloudFog;

  @Inject(method = "setupFog", at = @At("RETURN"))
  private void sui$applyFog(int pass, float partialTicks, CallbackInfo callback) {
    boolean terrain = GlobalOptions.animationEnabled("terrain_fog"), liquid = GlobalOptions.animationEnabled("fluid_fog");
    boolean adjusted = GlobalOptions.fogStart != 75 || GlobalOptions.fogEnd != 100;
    if ((terrain && liquid && !adjusted) || cloudFog) return;
    Minecraft minecraft = Minecraft.getMinecraft();
    Entity viewer = minecraft.getRenderViewEntity();
    if (viewer == null || minecraft.theWorld == null) return;
    if (viewer instanceof EntityLivingBase && ((EntityLivingBase) viewer).isPotionActive(Potion.blindness)) return;
    Block block = ViewOverlaysModule.fogBlock(ActiveRenderInfo.getBlockAtEntityViewpoint(minecraft.theWorld, viewer, partialTicks));
    Material material = block.getMaterial();
    if (material == Material.water || material == Material.lava) {
      if (!liquid) GlStateManager.disableFog();
    } else if (!terrain && pass != -1) {
      GlStateManager.setFogStart(100000.0F);
      GlStateManager.setFogEnd(100001.0F);
      GlStateManager.disableFog();
    } else if (adjusted && pass != -1
        && !minecraft.theWorld.provider.doesXZShowFog((int) viewer.posX, (int) viewer.posZ)) {
      float start = farPlaneDistance * GlobalOptions.fogStart / 100F;
      float end = Math.max(start + 1F, farPlaneDistance * GlobalOptions.fogEnd / 100F);
      GlStateManager.setFogStart(start);
      GlStateManager.setFogEnd(end);
    }
  }
}
