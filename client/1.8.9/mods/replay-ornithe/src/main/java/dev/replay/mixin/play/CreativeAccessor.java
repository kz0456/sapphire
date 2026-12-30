package dev.replay.mixin.play;

import net.minecraft.client.gui.inventory.GuiContainerCreative;
import net.minecraft.creativetab.CreativeTabs;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(GuiContainerCreative.class)
public interface CreativeAccessor {
  @Accessor("currentScroll")
  void play$currentScroll(float value);

  @Invoker("setCurrentCreativeTab")
  void play$tab(CreativeTabs tab);

  @Invoker("updateCreativeSearch")
  void play$search();
}
