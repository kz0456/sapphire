package dev.sui.mixin;

import dev.sui.feature.hurttint.HurtRecord;
import net.minecraft.entity.EntityLivingBase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/**
 * Stores how the last hit on a living entity landed, for Damage Tint.
 *
 * <p>Zero means it was a regular one or there was none.
 */
@Mixin(EntityLivingBase.class)
public abstract class HurtTintLivingEntityMixin implements HurtRecord {
  @Unique private int sui$kind;
  @Unique private int sui$hurtAt;
  @Unique private int sui$critAt;

  @Override public int sui$hurtKind() { return sui$kind; }

  @Override public void sui$setHurtKind(int kind) { sui$kind = kind; }

  @Override public int sui$hurtStamp() { return sui$hurtAt; }

  @Override public void sui$setHurtStamp(int stamp) { sui$hurtAt = stamp; }

  @Override public int sui$critStamp() { return sui$critAt; }

  @Override public void sui$setCritStamp(int stamp) { sui$critAt = stamp; }
}
