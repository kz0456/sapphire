package dev.replay.v;

import dev.replay.mixin.play.SpriteAccessor;
import dev.replay.mixin.play.TextureMapAccessor;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.renderer.texture.TextureUtil;
import net.minecraft.client.resources.data.AnimationMetadataSection;

/**
 * Sets animated textures such as water and fire to the state of a tick, however it was reached.
 */
final class AnimatedTextures {
  private AnimatedTextures() {}

  static void at(int tick) {
    TextureMap map = Minecraft.getMinecraft().getTextureMapBlocks();
    GlStateManager.bindTexture(map.getGlTextureId());
    for (TextureAtlasSprite sprite : ((TextureMapAccessor) map).play$listAnimatedSprites()) {
      // the clock and the compass are left out
      if (sprite.getClass() == TextureAtlasSprite.class) set(sprite, tick);
    }
  }

  private static void set(TextureAtlasSprite sprite, int tick) {
    SpriteAccessor s = (SpriteAccessor) sprite;
    AnimationMetadataSection times = s.play$animationMetadata();
    List<int[][]> frames = s.play$framesTextureData();
    if (times == null || frames.isEmpty()) return;
    int count = times.getFrameCount() == 0 ? frames.size() : times.getFrameCount(), length = 0;
    for (int i = 0; i < count; i++) length += Math.max(1, times.getFrameTimeSingle(i));
    int left = Math.floorMod(tick, length), at = 0;
    while (left >= Math.max(1, times.getFrameTimeSingle(at))) left -= Math.max(1, times.getFrameTimeSingle(at++));
    int frame = times.getFrameIndex(at);
    if (frame < 0 || frame >= frames.size()) return;
    s.play$frameCounter(at);
    if (left > 0 && times.isInterpolate()) {
      s.play$tickCounter(left - 1);
      // draws the mix of the two frames
      sprite.updateAnimation();
      return;
    }
    s.play$tickCounter(left);
    TextureUtil.uploadTextureMipmap(frames.get(frame), sprite.getIconWidth(), sprite.getIconHeight(), s.play$originX(),
        s.play$originY(), false, false);
  }
}
