package yt.ren.astatine.mixin.terrain;

import net.minecraft.client.Minecraft;
import net.minecraft.client.render.texture.TextureAtlas;
import net.minecraft.client.resource.model.BlockModelShaper;
import org.apache.logging.log4j.LogManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import yt.ren.astatine.terrain.TerrainTables;

/**
 * Creates the terrain tables for new block models while loading, and drops the ones of the old models.
 */
@Mixin(BlockModelShaper.class)
public abstract class BlockModelShaperMixin {
	@Inject(method = "rebuildCache", at = @At("RETURN"))
	private void astatine$modelsChanged(CallbackInfo callback) {
		TerrainTables.resourcesChanged();
		TextureAtlas atlas = Minecraft.getInstance().getBlocksAtlas();
		if (atlas == null) {
			return;
		}
		try {
			TerrainTables.prepare((BlockModelShaper) (Object) this, atlas);
		} catch (Throwable throwable) {
			// the first world reload creates them instead
			TerrainTables.resourcesChanged();
			LogManager.getLogger("Astatine/Terrain").warn("Could not prepare the terrain tables while loading", throwable);
		}
	}
}
