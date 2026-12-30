package dev.envoy.mixins;

import net.minecraft.block.Block;
import net.minecraft.item.ItemBucket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ItemBucket.class)
public interface RelayItemBucketAccessor {
    @Accessor("isFull")
    Block relay$getContainedBlock();
}
