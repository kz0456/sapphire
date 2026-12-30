package dev.hcfopt.mixin;

import dev.hcfopt.FlowMemo;
import net.minecraft.block.BlockLiquid;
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
    private Vec3 getFlowVector(IBlockAccess world, int x, int y, int z) {
        throw new AssertionError();
    }

    @Redirect(method = "modifyEntityVelocity", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/block/BlockLiquid;getFlowVector(Lnet/minecraft/world/IBlockAccess;III)Lnet/minecraft/util/Vec3;"), require = 0)
    private Vec3 hcfopt$rememberedFlow(BlockLiquid self, IBlockAccess world, int x, int y, int z) {
        if (!FlowMemo.usable(world)) return getFlowVector(world, x, y, z);
        Vec3 known = FlowMemo.get(self, x, y, z);
        if (known != null) {
            if (FlowMemo.CHECK) FlowMemo.verify(known, getFlowVector(world, x, y, z));
            return known;
        }
        Vec3 flow = getFlowVector(world, x, y, z);
        FlowMemo.put(self, x, y, z, flow);
        return flow;
    }
}
