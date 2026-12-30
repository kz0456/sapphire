package dev.replay.mixin.record;

import net.minecraft.client.gui.inventory.GuiContainerCreative;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(GuiContainerCreative.class)
public interface CreativeReader {
  @Accessor("currentScroll")
  float record$currentScroll();

  @Accessor("selectedTabIndex")
  static int record$tab() {
    throw new AssertionError();
  }
}
