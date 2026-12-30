package yt.ren.astatine.mixin.shaderpack;

import net.minecraft.client.options.GameOptions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import yt.ren.astatine.shaderpack.Shaderpacks;

/**
 * Applies the pack's cloud setting.
 *
 * <p>1.7.10 has no option for it: renderClouds() says whether clouds are drawn at all, and the choice between fancy and
 * fast follows the graphics setting (see {@link WorldRendererPhasesMixin}).
 */
@Mixin(GameOptions.class)
public abstract class GameOptionsMixin {
	@Inject(method = "renderClouds()Z", at = @At("RETURN"), cancellable = true)
	private void astatine$cloudRenderMode(CallbackInfoReturnable<Boolean> callback) {
		if (callback.getReturnValueZ() && Shaderpacks.isActive() && Shaderpacks.cloudRenderMode(-1) == 0) {
			callback.setReturnValue(false);
		}
	}
}
