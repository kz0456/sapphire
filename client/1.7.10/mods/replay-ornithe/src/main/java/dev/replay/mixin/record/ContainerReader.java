package dev.replay.mixin.record;

import net.minecraft.client.gui.inventory.GuiContainer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(GuiContainer.class)
public interface ContainerReader {
  @Accessor("dragSplitting")
  boolean record$dragSplitting();

  @Accessor("dragSplittingLimit")
  int record$dragSplittingLimit();
}
