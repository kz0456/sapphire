package dev.replay.mixin.play;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.replay.play.PlayHooks;
import dev.sapphire.replay.ReplayState;
import java.util.Random;
import net.minecraft.entity.Entity;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = Entity.class, priority = 2000)
public abstract class EntityMixin {
  /**
   * Makes everything random about an entity the same in every playback.
   *
   * <p>Sarcio uses its own Random.
   */
  @WrapOperation(method = "<init>", at = @At(value = "FIELD", target = "Lnet/minecraft/entity/Entity;rand:Ljava/util/Random;",
      opcode = Opcodes.PUTFIELD))
  private void play$sameEachTime(Entity entity, Random random, Operation<Void> original) {
    if (ReplayState.scene) random.setSeed(PlayHooks.nextSeed());
    original.call(entity, random);
  }
}
