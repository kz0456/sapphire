package dev.replay.mixin.render;

import net.minecraft.client.Minecraft;
import net.minecraft.client.shader.Framebuffer;
import net.minecraft.entity.EntityLivingBase;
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
   * Sets the view entity.
   *
   * <p>The field is public in this version, and the accessor is kept so that both versions read the same.
   */
  @Accessor("renderViewEntity")
  void replay$setViewEntity(EntityLivingBase entity);
}
