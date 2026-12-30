package dev.sui.mixin;

import net.minecraft.entity.EntityLivingBase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Exposes {@code EntityLivingBase.getArmSwingAnimationEnd}, which is private in 1.8.9.
 */
@Mixin(EntityLivingBase.class)
public interface OldAnimationsLivingBaseInvoker {
  @Invoker("getArmSwingAnimationEnd")
  int sui$armSwingEnd();
}
