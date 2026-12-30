package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.sui.hud.InventoryModel;
import net.minecraft.client.gui.inventory.GuiInventory;
import net.minecraft.entity.EntityLivingBase;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(GuiInventory.class)
public abstract class InventoryModelMixin {
  @WrapMethod(method = "drawEntityOnScreen", require = 1)
  private static void sui$preview(int x, int y, int scale, float mouseX, float mouseY, EntityLivingBase entity,
                                   Operation<Void> original) {
    InventoryModel.begin();
    try {
      original.call(x, y, scale, mouseX, mouseY, entity);
    } finally {
      InventoryModel.end();
    }
  }
}
