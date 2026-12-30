package dev.replay.mixin.play;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(targets = "net.minecraft.client.gui.inventory.GuiContainerCreative$ContainerCreative")
public interface CreativeListAccessor {
  @Invoker("scrollTo")
  void play$scrollTo(float position);
}
