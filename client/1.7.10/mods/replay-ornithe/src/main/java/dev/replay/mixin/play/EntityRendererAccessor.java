package dev.replay.mixin.play;

import java.util.Random;
import net.minecraft.client.renderer.EntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(EntityRenderer.class)
public interface EntityRendererAccessor {
  @Accessor("fogColor1")
  float play$fogColor1();
  @Accessor("fogColor1")
  void play$fogColor1(float value);

  @Accessor("fogColor2")
  void play$fogColor2(float value);

  @Accessor("fovModifierHand")
  float play$fovModifierHand();
  @Accessor("fovModifierHand")
  void play$fovModifierHand(float value);

  @Accessor("fovModifierHandPrev")
  void play$fovModifierHandPrev(float value);

  @Accessor("bossColorModifier")
  float play$bossColorModifier();
  @Accessor("bossColorModifier")
  void play$bossColorModifier(float value);

  @Accessor("bossColorModifierPrev")
  void play$bossColorModifierPrev(float value);

  @Accessor("torchFlickerX")
  float play$torchFlickerX();
  @Accessor("torchFlickerX")
  void play$torchFlickerX(float value);

  @Accessor("torchFlickerDX")
  void play$torchFlickerDX(float value);

  @Accessor("lightmapUpdateNeeded")
  void play$lightmapUpdateNeeded(boolean value);

  @Accessor("rendererUpdateCount")
  void play$rendererUpdateCount(int value);

  @Accessor("random")
  Random play$random();
}
