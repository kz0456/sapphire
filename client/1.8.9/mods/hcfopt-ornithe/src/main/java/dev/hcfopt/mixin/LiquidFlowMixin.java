package dev.hcfopt.mixin;

import dev.hcfopt.FlowMemo;
import net.minecraft.block.BlockLiquid;
import net.minecraft.util.BlockPos;
import net.minecraft.util.Vec3;
import net.minecraft.world.IBlockAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Remembers the flow that pushes an entity in a liquid for the rest of the entity update (see {@link FlowMemo}).
 */
@Mixin(BlockLiquid.class)
abstract class LiquidFlowMixin {
    @Shadow
    protected abstract Vec3 getFlowVector(IBlockAccess world, BlockPos pos);

    @Redirect(method = "modifyAcceleration", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/block/BlockLiquid;getFlowVector(Lnet/minecraft/world/IBlockAccess;Lnet/minecraft/util/BlockPos;)Lnet/minecraft/util/Vec3;"), require = 0)
    private Vec3 hcfopt$rememberedFlow(BlockLiquid self, IBlockAccess world, BlockPos pos) {
        if (!FlowMemo.usable(world)) return getFlowVector(world, pos);
        int x = pos.getX(), y = pos.getY(), z = pos.getZ();
        Vec3 known = FlowMemo.get(self, x, y, z);
        if (known != null) {
            if (FlowMemo.CHECK) FlowMemo.verify(known, getFlowVector(world, pos));
            return known;
        }
        Vec3 flow = getFlowVector(world, pos);
        FlowMemo.put(self, x, y, z, flow);
        return flow;
    }
}
