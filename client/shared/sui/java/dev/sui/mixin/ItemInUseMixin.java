package dev.sui.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.inventory.Container;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Keeps blocking, eating or drawing a bow when the server sends the held item again.
 *
 * <p>Servers do this when a hit wears the sword or a plugin updates the inventory. The game compares the stack objects and
 * would stop, while the server goes on. A different slot, item, name or count still ends it, as it does on the server.
 * So does a window opened by the server, such as a queue menu on right click.
 */
@Mixin(EntityPlayer.class)
public abstract class ItemInUseMixin {
  @Shadow public InventoryPlayer inventory;
  @Shadow private ItemStack itemInUse;
  @Shadow public Container inventoryContainer;
  @Shadow public Container openContainer;
  @Unique private int sui$useSlot;

  @Inject(method = "setItemInUse", at = @At("HEAD"), require = 1)
  private void sui$rememberSlot(ItemStack stack, int duration, CallbackInfo ci) {
    sui$useSlot = inventory.currentItem;
  }

  @Inject(method = "onUpdate", at = @At("HEAD"), require = 1)
  private void sui$keepUsing(CallbackInfo ci) {
    if (itemInUse == null || openContainer != inventoryContainer || inventory.currentItem != sui$useSlot || (Object) this != Minecraft.getMinecraft().thePlayer) return;
    ItemStack held = inventory.getCurrentItem();
    if (held != null && held != itemInUse && held.getItem() == itemInUse.getItem() && held.stackSize == itemInUse.stackSize
        && held.getMetadata() >= itemInUse.getMetadata() && ItemStack.areItemStackTagsEqual(held, itemInUse)) {
      itemInUse = held;
    }
  }
}
