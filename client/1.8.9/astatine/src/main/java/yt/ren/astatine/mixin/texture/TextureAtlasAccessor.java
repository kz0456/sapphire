package yt.ren.astatine.mixin.texture;

import net.minecraft.client.render.texture.TextureAtlas;
import net.minecraft.client.render.texture.TextureAtlasSprite;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import java.util.Map;

/**
 * Exposes the atlas's stitched sprites by name for connected textures, and its mip level for the PBR textures of shader
 * packs.
 */
@Mixin(TextureAtlas.class)
public interface TextureAtlasAccessor {
	@Accessor("stitchedSprites")
	Map<String, TextureAtlasSprite> astatine$stitchedSprites();

	@Accessor("maxMipLevel")
	int astatine$maxMipLevel();
}
