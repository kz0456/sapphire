package dev.sui.mixin;

import net.minecraft.client.renderer.EntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Returns the FOV of this frame including zoom, which Hitboxes uses to size lines in screen pixels.
 */
@Mixin(EntityRenderer.class)
public interface HitboxesFovInvoker {
  @Invoker("getFOVModifier")
  float sui$hitboxFov(float partialTicks, boolean useFovSetting);
}
