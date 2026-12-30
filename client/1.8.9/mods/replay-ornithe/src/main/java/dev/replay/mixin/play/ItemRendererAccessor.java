package dev.replay.mixin.play;

import net.minecraft.client.renderer.ItemRenderer;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ItemRenderer.class)
public interface ItemRendererAccessor {
  @Accessor("itemToRender")
  ItemStack play$itemToRender();
  @Accessor("itemToRender")
  void play$itemToRender(ItemStack value);

  @Accessor("equippedProgress")
  float play$equippedProgress();
  @Accessor("equippedProgress")
  void play$equippedProgress(float value);

  @Accessor("prevEquippedProgress")
  void play$prevEquippedProgress(float value);

  @Accessor("equippedItemSlot")
  void play$equippedItemSlot(int value);
}
