package yt.ren.astatine.mixin.geometry;

import net.minecraft.client.resource.model.ModelIdentifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Chooses one of the two fixed names of the vanilla potion provider without creating new ones.
 *
 * <p>Models still come from the active pack.
 */
@Mixin(targets = "net.minecraft.client.render.entity.ItemRenderer$89602189")
public abstract class PotionModelLocationMixin {
	@Unique private static final ModelIdentifier astatine$splash = new ModelIdentifier("bottle_splash", "inventory");
	@Unique private static final ModelIdentifier astatine$drinkable = new ModelIdentifier("bottle_drinkable", "inventory");

	@Redirect(method = "getModelLocation", at = @At(value = "NEW",
		target = "(Ljava/lang/String;Ljava/lang/String;)Lnet/minecraft/client/resource/model/ModelIdentifier;"), require = 2)
	private ModelIdentifier astatine$bottle(String name, String variant) {
		if ("inventory".equals(variant)) {
			if ("bottle_splash".equals(name)) return astatine$splash;
			if ("bottle_drinkable".equals(name)) return astatine$drinkable;
		}
		return new ModelIdentifier(name, variant);
	}
}
