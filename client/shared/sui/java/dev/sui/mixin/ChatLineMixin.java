package dev.sui.mixin;

import dev.sui.chat.WholeMessage;
import net.minecraft.client.gui.ChatLine;
import net.minecraft.util.IChatComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/**
 * Keeps the message a wrapped line came from.
 */
@Mixin(ChatLine.class)
public abstract class ChatLineMixin implements WholeMessage {
  @Unique private IChatComponent sui$message;

  @Override
  public IChatComponent sui$whole() {
    return this.sui$message;
  }

  @Override
  public void sui$whole(IChatComponent message) {
    this.sui$message = message;
  }
}
