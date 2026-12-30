package dev.replay.mixin.render;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.replay.render.Scene;
import net.minecraft.client.gui.GuiNewChat;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value = GuiNewChat.class, priority = 2000)
public abstract class GuiNewChatMixin {
  @WrapMethod(method = "drawChat")
  private void replay$chat(int updateCounter, Operation<Void> original) {
    if (Scene.view == null || Scene.view.chat) original.call(updateCounter);
  }
}
