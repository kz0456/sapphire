package dev.sui.mixin;

import net.minecraft.client.gui.GuiTextField;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Exposes the position of a {@code GuiTextField}, which is private in 1.7.10.
 */
@Mixin(GuiTextField.class)
public interface GuiTextFieldAccessor {
  @Accessor("xPosition") int sui$getX();
  @Accessor("xPosition") void sui$setX(int x);
  @Accessor("yPosition") int sui$getY();
  @Accessor("yPosition") void sui$setY(int y);
}
