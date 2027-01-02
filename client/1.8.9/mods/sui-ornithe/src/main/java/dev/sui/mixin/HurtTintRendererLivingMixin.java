package dev.sui.mixin;

import dev.sui.Sui;
import dev.sui.feature.hurttint.HurtTintModule;
import dev.sui.feature.hurttint.LegacyHitColor;
import java.nio.Buffer;
import java.nio.FloatBuffer;
import net.minecraft.client.renderer.entity.RendererLivingEntity;
import net.minecraft.entity.EntityLivingBase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Changes the overlay color just before it is handed to the texture combiner.
 *
 * <p>This is a redirect as it runs for every living entity, and an injection would create a callback object each time.
 */
@Mixin(RendererLivingEntity.class)
public abstract class HurtTintRendererLivingMixin {
  @Shadow protected FloatBuffer brightnessBuffer;

  @Redirect(method = "setBrightness",
      at = @At(value = "INVOKE", target = "Ljava/nio/FloatBuffer;flip()Ljava/nio/Buffer;", ordinal = 0, remap = false),
      require = 0)
  private Buffer sui$hurtTint(FloatBuffer buffer, EntityLivingBase entity, float partialTicks, boolean combineTextures) {
    sui$tint(entity, partialTicks);
    return buffer.flip();
  }

  @Unique
  private void sui$tint(EntityLivingBase entity, float partialTicks) {
    try {
      if (entity.hurtTime <= 0 && entity.deathTime <= 0 || LegacyHitColor.active()) return;
      HurtTintModule module = HurtTintModule.active();
      if (module == null || module.looksLikeGame(entity)) return;
      int argb = module.overlay(entity, partialTicks);
      float red = (argb >> 16 & 255) / 255F;
      float green = (argb >> 8 & 255) / 255F;
      float blue = (argb & 255) / 255F;
      float alpha = (argb >>> 24) / 255F;
      brightnessBuffer.position(0);
      brightnessBuffer.put(red).put(green).put(blue).put(alpha);
    } catch (Throwable error) {
      Sui.reportOnce("damage tint overlay", error);
    }
  }
}
