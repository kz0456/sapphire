package dev.replay.mixin.play;

import net.minecraft.client.gui.GuiIngame;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(GuiIngame.class)
public interface GuiIngameAccessor {
  @Accessor("updateCounter")
  int play$updateCounter();
  @Accessor("updateCounter")
  void play$updateCounter(int value);

  @Accessor("recordPlaying")
  String play$recordPlaying();
  @Accessor("recordPlaying")
  void play$recordPlaying(String value);

  @Accessor("recordPlayingUpFor")
  int play$recordPlayingUpFor();
  @Accessor("recordPlayingUpFor")
  void play$recordPlayingUpFor(int value);

  @Accessor("recordIsPlaying")
  boolean play$recordIsPlaying();
  @Accessor("recordIsPlaying")
  void play$recordIsPlaying(boolean value);

  @Accessor("remainingHighlightTicks")
  void play$remainingHighlightTicks(int value);

  @Accessor("highlightingItemStack")
  void play$highlightingItemStack(ItemStack value);
}
