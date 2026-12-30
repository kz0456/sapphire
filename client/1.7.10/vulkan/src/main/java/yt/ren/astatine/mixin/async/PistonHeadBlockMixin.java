package yt.ren.astatine.mixin.async;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.block.PistonHeadBlock;
import net.minecraft.client.render.texture.Sprite;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import yt.ren.astatine.terrain.async.MeshThread;

/**
 * Applies the forced sprite of a piston head only to the moving piston that the game thread is drawing, never to a mesh
 * worker.
 */
@Mixin(PistonHeadBlock.class)
public abstract class PistonHeadBlockMixin {
	@ModifyExpressionValue(
		method = "getSprite",
		at = @At(value = "FIELD", target = "Lnet/minecraft/block/PistonHeadBlock;forcedSprite:Lnet/minecraft/client/render/texture/Sprite;", opcode = Opcodes.GETFIELD),
		require = 2
	)
	private Sprite astatine$notOnWorkers(Sprite sprite) {
		return sprite != null && Thread.currentThread() instanceof MeshThread ? null : sprite;
	}
}
