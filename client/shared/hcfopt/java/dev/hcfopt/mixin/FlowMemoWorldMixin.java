package dev.hcfopt.mixin;

import dev.hcfopt.FlowMemo;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Remembers the flow of liquids during one entity update of the client world, see {@link FlowMemo}.
 */
@Mixin(World.class)
abstract class FlowMemoWorldMixin {
    @Inject(method = "updateEntities", at = @At("HEAD"), require = 0)
    private void hcfopt$flowMemoBegin(CallbackInfo ci) {
        FlowMemo.begin((World) (Object) this);
    }

    @Inject(method = "updateEntities", at = @At("RETURN"), require = 0)
    private void hcfopt$flowMemoEnd(CallbackInfo ci) {
        FlowMemo.end((World) (Object) this);
    }
}
