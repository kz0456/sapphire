package dev.sui.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.inventory.GuiChest;
import net.minecraft.client.gui.inventory.GuiInventory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Leaves text input off in containers.
 *
 * <p>Pylon only uses {@code screenOpened} to switch text composition of SDL, and both vanilla screens use key events,
 * which Pylon delivers separately. Creative search, chat and subclasses with their own text fields are not affected.
 *
 * <p>The screen given to a call is not always the one left open: in creative, the survival inventory opens the creative one
 * from its own {@code initGui}, and the outer call returns last.
 */
@Mixin(Minecraft.class)
public abstract class PylonContainerInputMixin {
  @Shadow public GuiScreen currentScreen;

  @ModifyArg(method = "displayGuiScreen", at = @At(value = "INVOKE", remap = false,
      target = "Lpl/tomgirl/pylon/game/GameHooks;screenOpened(Ljava/lang/Object;)V"), require = 1)
  private Object sui$textInputScreen(Object requested) {
    if (currentScreen == null) return null;
    Class<?> type = currentScreen.getClass();
    return type == GuiInventory.class || type == GuiChest.class ? null : currentScreen;
  }
}
