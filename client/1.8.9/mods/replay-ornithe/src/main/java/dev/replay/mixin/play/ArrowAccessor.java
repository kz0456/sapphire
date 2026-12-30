package dev.replay.mixin.play;

import net.minecraft.block.Block;
import net.minecraft.entity.projectile.EntityArrow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(EntityArrow.class)
public interface ArrowAccessor {
  @Accessor("inGround") boolean play$inGround();
  @Accessor("inGround") void play$inGround(boolean stuck);
  @Accessor("xTile") void play$blockX(int x);
  @Accessor("yTile") void play$blockY(int y);
  @Accessor("zTile") void play$blockZ(int z);
  @Accessor("inTile") void play$block(Block block);
  @Accessor("inData") void play$blockData(int meta);
}
