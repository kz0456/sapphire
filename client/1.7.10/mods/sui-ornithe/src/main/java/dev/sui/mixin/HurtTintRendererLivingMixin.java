package dev.sui.mixin;

import dev.sui.Sui;
import dev.sui.feature.hurttint.HurtTintModule;
import net.minecraft.client.renderer.entity.RendererLivingEntity;
import net.minecraft.entity.EntityLivingBase;
import org.spongepowered.asm.mixin.Mixin;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Gives the chosen color to the hurt flash, still darkened by the light.
 *
 * <p>In this version it is a second translucent pass over the model and its armor, colored {@code (light, 0, 0, 0.4)}.
 *
 * <p>This is a redirect as it runs for every color call of every living entity, and a wrapped operation would box four
 * floats each time.
 */
@Mixin(RendererLivingEntity.class)
public abstract class HurtTintRendererLivingMixin {
  @Redirect(method = "doRender(Lnet/minecraft/entity/EntityLivingBase;DDDFF)V",
      at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL11;glColor4f(FFFF)V", remap = false),
      require = 0)
  private void sui$hurtTint(float red, float green, float blue, float alpha,
      EntityLivingBase entity, double x, double y, double z, float yaw, float partialTicks) {
    float r = red, g = green, b = blue, a = alpha;
    try {
      boolean flash = green == 0F && blue == 0F && alpha == 0.4F && (entity.hurtTime > 0 || entity.deathTime > 0);
      HurtTintModule module = flash ? HurtTintModule.active() : null;
      if (module != null && !module.looksLikeGame(entity)) {
        int argb = module.overlay(entity, partialTicks);
        float light = red;
        r = (argb >> 16 & 255) / 255F * light;
        g = (argb >> 8 & 255) / 255F * light;
        b = (argb & 255) / 255F * light;
        a = (argb >>> 24) / 255F;
      }
    } catch (Throwable error) {
      Sui.reportOnce("damage tint overlay", error);
      r = red; g = green; b = blue; a = alpha;
    }
    GL11.glColor4f(r, g, b, a);
  }
}
