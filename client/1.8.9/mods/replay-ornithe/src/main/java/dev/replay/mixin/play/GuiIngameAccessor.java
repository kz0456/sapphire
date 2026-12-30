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

  @Accessor("titlesTimer")
  int play$titlesTimer();
  @Accessor("titlesTimer")
  void play$titlesTimer(int value);

  @Accessor("displayedTitle")
  String play$displayedTitle();
  @Accessor("displayedTitle")
  void play$displayedTitle(String value);

  @Accessor("displayedSubTitle")
  String play$displayedSubTitle();
  @Accessor("displayedSubTitle")
  void play$displayedSubTitle(String value);

  @Accessor("titleFadeIn")
  int play$titleFadeIn();
  @Accessor("titleFadeIn")
  void play$titleFadeIn(int value);

  @Accessor("titleDisplayTime")
  int play$titleDisplayTime();
  @Accessor("titleDisplayTime")
  void play$titleDisplayTime(int value);

  @Accessor("titleFadeOut")
  int play$titleFadeOut();
  @Accessor("titleFadeOut")
  void play$titleFadeOut(int value);

  @Accessor("playerHealth")
  void play$playerHealth(int value);

  @Accessor("lastPlayerHealth")
  void play$lastPlayerHealth(int value);

  @Accessor("lastSystemTime")
  void play$lastSystemTime(long value);

  @Accessor("healthUpdateCounter")
  void play$healthUpdateCounter(long value);
}
