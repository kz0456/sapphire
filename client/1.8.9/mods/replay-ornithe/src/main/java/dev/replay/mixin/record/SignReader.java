package dev.replay.mixin.record;

import net.minecraft.client.gui.inventory.GuiEditSign;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(GuiEditSign.class)
public interface SignReader {
  @Accessor("editLine")
  int record$editLine();
}
