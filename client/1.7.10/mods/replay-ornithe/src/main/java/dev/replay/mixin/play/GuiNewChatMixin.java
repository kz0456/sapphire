package dev.replay.mixin.play;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.sapphire.replay.ReplayState;
import net.minecraft.client.gui.GuiNewChat;
import net.minecraft.util.IChatComponent;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Limits the chat of a replay to the recorded lines, which go straight into its list.
 */
@Mixin(value = GuiNewChat.class, priority = 2000)
public abstract class GuiNewChatMixin {
  @WrapMethod(method = "printChatMessageWithOptionalDeletion")
  private void play$line(IChatComponent text, int id, Operation<Void> original) {
    if (!ReplayState.active) original.call(text, id);
  }
}
