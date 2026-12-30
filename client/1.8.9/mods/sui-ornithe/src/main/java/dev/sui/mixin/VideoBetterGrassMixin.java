package dev.sui.mixin;

import dev.sui.config.GlobalOptions;
import dev.sui.render.BetterGrassModel;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.block.BlockGrass;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.renderer.BlockModelShapes;
import net.minecraft.client.resources.model.IBakedModel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BlockModelShapes.class)
public abstract class VideoBetterGrassMixin {
  @Unique private final Map<IBakedModel, IBakedModel> sui$betterGrass = new IdentityHashMap<>();

  @Inject(method = "getModelForState", at = @At("RETURN"), cancellable = true, require = 0)
  private void sui$grass(IBlockState state, CallbackInfoReturnable<IBakedModel> cir) {
    if (!GlobalOptions.betterGrass || !(state.getBlock() instanceof BlockGrass) || state.getValue(BlockGrass.SNOWY)) return;
    IBakedModel base = cir.getReturnValue();
    if (base == null) return;
    synchronized (sui$betterGrass) {
      IBakedModel wrapped = sui$betterGrass.get(base);
      if (wrapped == null) {
        wrapped = new BetterGrassModel(base);
        sui$betterGrass.put(base, wrapped);
      }
      cir.setReturnValue(wrapped);
    }
  }
}
