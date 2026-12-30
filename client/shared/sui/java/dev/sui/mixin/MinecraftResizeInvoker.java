package dev.sui.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Lets the Resolution setting run the game's own resize, which creates a new framebuffer and lays out menus again.
 */
@Mixin(Minecraft.class)
public interface MinecraftResizeInvoker {
  @Invoker("resize")
  void sui$resize(int width, int height);
}
