package dev.replay.mixin.render;

import net.minecraft.client.Minecraft;
import net.minecraft.client.shader.Framebuffer;
import net.minecraft.entity.Entity;
import net.minecraft.util.Timer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Minecraft.class)
public interface MinecraftAccessor {
  @Accessor("framebufferMc")
  void replay$setFramebuffer(Framebuffer framebuffer);

  @Accessor("timer")
  Timer replay$timer();

  /**
   * Sets the view entity without changing the mob vision shaders, which setRenderViewEntity does.
   */
  @Accessor("renderViewEntity")
  void replay$setViewEntity(Entity entity);
}
