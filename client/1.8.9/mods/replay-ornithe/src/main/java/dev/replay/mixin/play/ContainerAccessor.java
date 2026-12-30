package dev.replay.mixin.play;

import java.util.Set;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(GuiContainer.class)
public interface ContainerAccessor {
  @Accessor("dragSplittingSlots")
  Set<Slot> play$dragSplittingSlots();

  @Accessor("dragSplitting")
  void play$dragSplitting(boolean value);

  @Accessor("dragSplittingLimit")
  void play$dragSplittingLimit(int value);

  @Invoker("updateDragSplitting")
  void play$updateDrag();
}
