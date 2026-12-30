package dev.replay.mixin.play;

import net.minecraft.client.gui.GuiScreenBook;
import net.minecraft.nbt.NBTTagList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(GuiScreenBook.class)
public interface BookAccessor {
  @Accessor("currPage")
  void play$currPage(int value);

  @Accessor("bookTotalPages")
  void play$bookTotalPages(int value);

  @Accessor("bookPages")
  void play$bookPages(NBTTagList value);

  @Accessor("bookTitle")
  void play$bookTitle(String value);

  @Accessor("bookGettingSigned")
  void play$bookGettingSigned(boolean value);

  @Invoker("updateButtons")
  void play$updateButtons();
}
