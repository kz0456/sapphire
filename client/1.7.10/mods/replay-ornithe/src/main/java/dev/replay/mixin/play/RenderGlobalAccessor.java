package dev.replay.mixin.play;

import java.util.Map;
import net.minecraft.client.renderer.DestroyBlockProgress;
import net.minecraft.client.renderer.RenderGlobal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(RenderGlobal.class)
public interface RenderGlobalAccessor {
  @Accessor("damagedBlocks")
  Map<Integer, DestroyBlockProgress> play$damagedBlocks();

  @Accessor("cloudTickCounter")
  void play$cloudTickCounter(int value);
}
