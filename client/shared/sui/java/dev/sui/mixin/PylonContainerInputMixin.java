package dev.sui.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.inventory.GuiChest;
import net.minecraft.client.gui.inventory.GuiInventory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Leaves text input off in containers.
 *
 * <p>Pylon only uses {@code screenOpened} to switch text composition of SDL, and both vanilla screens use key events,
 * which Pylon delivers separately. Creative search, chat and subclasses with their own text fields are not affected.
 */
@Mixin(Minecraft.class)
public abstract class PylonContainerInputMixin {
  @ModifyArg(method = "displayGuiScreen", at = @At(value = "INVOKE", remap = false,
      target = "Lpl/tomgirl/pylon/game/GameHooks;screenOpened(Ljava/lang/Object;)V"), require = 1)
  private Object sui$textInputScreen(Object screen) {
    if (screen == null) return null;
    Class<?> type = screen.getClass();
    return type == GuiInventory.class || type == GuiChest.class ? null : screen;
  }
}
