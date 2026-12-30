package dev.replay.mixin.play;

import java.util.List;
import net.minecraft.client.gui.ChatLine;
import net.minecraft.client.gui.GuiNewChat;
import net.minecraft.util.IChatComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(GuiNewChat.class)
public interface ChatAccessor {
  @Accessor("chatLines")
  List<ChatLine> play$chatLines();

  @Accessor("drawnChatLines")
  List<ChatLine> play$drawnChatLines();

  @Accessor("scrollPos")
  int play$scrollPos();
  @Accessor("scrollPos")
  void play$scrollPos(int value);

  @Accessor("isScrolled")
  boolean play$isScrolled();
  @Accessor("isScrolled")
  void play$isScrolled(boolean value);

  @Invoker("setChatLine")
  void play$setChatLine(IChatComponent text, int id, int updateCounter, boolean displayOnly);
}
