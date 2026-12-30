package yt.ren.astatine.mixin.client;

import it.unimi.dsi.fastutil.objects.Object2ObjectOpenCustomHashMap;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.render.texture.Texture;
import net.minecraft.client.render.texture.TextureManager;
import net.minecraft.client.resource.Identifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import yt.ren.astatine.compat.TextureKeyStrategy;

@Mixin(TextureManager.class)
public abstract class TextureManagerMixin {
	@Shadow @Final @Mutable private Map<Identifier, Texture> textures;

	// keep one authoritative map for binds, registrations, deletes and pack reloads
	@Inject(method = "<init>", at = @At("RETURN"))
	private void astatine$textureKeys(CallbackInfo ci) {
		if (textures.getClass() == HashMap.class && textures.isEmpty()) {
			textures = new Object2ObjectOpenCustomHashMap<>(TextureKeyStrategy.INSTANCE);
		}
	}
}
