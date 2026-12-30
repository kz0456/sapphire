package dev.sui.mixin;

import net.minecraft.client.multiplayer.PlayerControllerMP;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.Container;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PlayerControllerMP.class)
public abstract class InventoryClickMixin {
  @Inject(method = "windowClick", at = @At("HEAD"), cancellable = true, require = 1)
  private void sui$ignoreStaleClick(int window, int slot, int button, int mode, EntityPlayer player,
      CallbackInfoReturnable<ItemStack> result) {
    // a screen can still receive input after the server replaced its container
    Container current = player.openContainer;
    if (current == null || current.windowId != window || slot >= current.inventorySlots.size()) {
      result.setReturnValue(null);
    }
  }
}
