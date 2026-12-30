package dev.replay.mixin.play;

import net.minecraft.client.gui.inventory.GuiEditSign;
import net.minecraft.tileentity.TileEntitySign;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(GuiEditSign.class)
public interface SignAccessor {
  @Accessor("tileSign")
  TileEntitySign play$tileSign();

  @Accessor("editLine")
  void play$editLine(int value);
}
