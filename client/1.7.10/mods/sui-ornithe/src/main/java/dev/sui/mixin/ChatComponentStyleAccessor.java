package dev.sui.mixin;

import net.minecraft.util.ChatComponentStyle;
import net.minecraft.util.ChatStyle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Reads an existing style without creating one for a plain entity label.
 */
@Mixin(ChatComponentStyle.class)
public interface ChatComponentStyleAccessor {
  @Accessor("style") ChatStyle sui$existingStyle();
}
