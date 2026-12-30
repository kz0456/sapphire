package dev.replay.mixin.play;

import java.util.List;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(TextureMap.class)
public interface TextureMapAccessor {
  @Accessor("listAnimatedSprites")
  List<TextureAtlasSprite> play$listAnimatedSprites();
}
