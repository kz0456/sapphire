package dev.replay.mixin.record;

import dev.replay.record.RecordHooks;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.gui.GuiNewChat;
import net.minecraft.util.IChatComponent;
import net.minecraft.util.IChatComponent$Serializer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GuiNewChat.class)
public abstract class ChatMixin {
  @WrapMethod(method = "printChatMessageWithOptionalDeletion")
  private void record$printing(IChatComponent text, int id, Operation<Void> original) {
    RecordHooks.printing(text);
    try {
      original.call(text, id);
    } finally {
      RecordHooks.printed();
    }
  }

  /**
   * Records a line as it is shown.
   *
   * @param displayOnly Whether the old lines are only being wrapped again.
   */
  @Inject(method = "setChatLine", at = @At("HEAD"))
  private void record$line(IChatComponent text, int id, int time, boolean displayOnly, CallbackInfo ci) {
    if (!displayOnly && RecordHooks.on()) RecordHooks.chatLine(id, IChatComponent$Serializer.componentToJson(text));
  }
}
