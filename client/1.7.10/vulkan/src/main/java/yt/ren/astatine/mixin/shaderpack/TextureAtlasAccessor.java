package yt.ren.astatine.mixin.shaderpack;

import java.util.Map;
import net.minecraft.client.render.texture.TextureAtlas;
import net.minecraft.client.render.texture.TextureAtlasSprite;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Exposes the atlas's stitched sprites, mip level and sprite folder for the PBR textures of shader packs.
 */
@Mixin(TextureAtlas.class)
public interface TextureAtlasAccessor {
	@Accessor("stitchedSprites")
	Map<String, TextureAtlasSprite> astatine$stitchedSprites();

	@Accessor("maxMipLevel")
	int astatine$maxMipLevel();

	/**
	 * Returns the folder of the sprites, "textures/blocks" or "textures/items".
	 */
	@Accessor("path")
	String astatine$path();
}
