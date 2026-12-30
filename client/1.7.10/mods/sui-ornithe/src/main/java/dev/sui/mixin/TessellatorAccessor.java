package dev.sui.mixin;

import net.minecraft.client.renderer.Tessellator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Lets a primitive be thrown away instead of drawn, like 1.8's WorldRenderer.finishDrawing.
 */
@Mixin(Tessellator.class)
public interface TessellatorAccessor {
  @Invoker("reset") void sui$reset();
  @Accessor("isDrawing") void sui$setDrawing(boolean drawing);
}
