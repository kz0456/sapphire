package dev.sui.mixin;

import net.minecraft.client.multiplayer.PlayerControllerMP;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(PlayerControllerMP.class)
public interface MiningStateAccess {
  @Accessor("blockHitDelay") void sui$setMiningDelay(int ticks);
  @Accessor("currentItemHittingBlock") void sui$setMiningItem(ItemStack stack);
}
