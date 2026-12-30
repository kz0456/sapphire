package dev.replay.mixin.play;

import net.minecraft.block.Block;
import net.minecraft.entity.projectile.EntityArrow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(EntityArrow.class)
public interface ArrowAccessor {
  @Accessor("inGround") boolean play$inGround();
  @Accessor("inGround") void play$inGround(boolean stuck);
  @Accessor("f_51937436") void play$blockX(int x);
  @Accessor("f_61457550") void play$blockY(int y);
  @Accessor("f_57317092") void play$blockZ(int z);
  @Accessor("f_07207777") void play$block(Block block);
  @Accessor("inData") void play$blockData(int meta);
}
