package yt.ren.astatine.mixin.terrain;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.render.block.entity.MovingBlockRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Keeps drawing a moved block until the mesh of its section is there.
 *
 * <p>The game stops the moment it lands, but the mesh gets it a few frames later. TerrainRenderer keeps the block in the
 * list until then.
 */
@Mixin(MovingBlockRenderer.class)
public abstract class MovingBlockRendererMixin {
	@ModifyExpressionValue(
		method = "render(Lnet/minecraft/block/entity/MovingBlockEntity;DDDF)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/block/entity/MovingBlockEntity;getProgress(F)F", ordinal = 0)
	)
	private float astatine$untilMeshed(float progress) {
		return Math.min(progress, 0.999F);
	}
}
