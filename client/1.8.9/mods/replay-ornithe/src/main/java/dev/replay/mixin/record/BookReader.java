package dev.replay.mixin.record;

import net.minecraft.client.gui.GuiScreenBook;
import net.minecraft.nbt.NBTTagList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(GuiScreenBook.class)
public interface BookReader {
  @Accessor("bookTitle")
  String record$bookTitle();

  @Accessor("bookPages")
  NBTTagList record$bookPages();

  @Accessor("currPage")
  int record$currPage();

  @Accessor("bookGettingSigned")
  boolean record$bookGettingSigned();
}
