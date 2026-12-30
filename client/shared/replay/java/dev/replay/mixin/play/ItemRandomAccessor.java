package dev.replay.mixin.play;

import java.util.Random;
import net.minecraft.item.Item;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Gives access to the random used for eating and for items that break.
 */
@Mixin(Item.class)
public interface ItemRandomAccessor {
  @Accessor("itemRand")
  static Random play$random() {
    throw new AssertionError();
  }
}
