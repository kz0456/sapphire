package yt.ren.astatine.mixin.shaderpack;

import net.irisshaders.iris.Iris;
import net.minecraft.client.Minecraft;
import net.minecraft.client.world.ClientWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import yt.ren.astatine.shaderpack.Shaderpacks;

/**
 * Applies the shader pack hooks of 1.8.9's MinecraftMixin (start, key bindings, dimension changes) to 1.7.10.
 */
@Mixin(Minecraft.class)
public abstract class MinecraftShaderpackMixin {
	@Inject(method = "init", at = @At("TAIL"))
	private void astatine$loadShaderpack(CallbackInfo callback) {
		Shaderpacks.load();
	}

	@Inject(method = "tick", at = @At("HEAD"))
	private void astatine$handleShaderpackKeys(CallbackInfo callback) {
		if (Shaderpacks.isInitialized()) {
			Iris.handleKeybinds((Minecraft) (Object) this);
		}
	}

	@Inject(method = "setWorld(Lnet/minecraft/client/world/ClientWorld;Ljava/lang/String;)V", at = @At("TAIL"))
	private void astatine$changeDimension(ClientWorld world, String message, CallbackInfo callback) {
		if (world != null && Shaderpacks.isInitialized()) {
			Shaderpacks.onDimensionChanged();
		}
	}
}
