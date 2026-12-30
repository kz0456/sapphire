package dev.replay.mixin.play;

import java.util.List;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.data.AnimationMetadataSection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(TextureAtlasSprite.class)
public interface SpriteAccessor {
  @Accessor("animationMetadata")
  AnimationMetadataSection play$animationMetadata();

  @Accessor("framesTextureData")
  List<int[][]> play$framesTextureData();

  @Accessor("frameCounter")
  void play$frameCounter(int value);

  @Accessor("tickCounter")
  void play$tickCounter(int value);

  @Accessor("originX")
  int play$originX();

  @Accessor("originY")
  int play$originY();
}
