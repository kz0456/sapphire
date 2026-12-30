package dev.replay.mixin.play;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.replay.play.PlayHooks;
import dev.sapphire.replay.ReplayState;
import net.minecraft.client.particle.EntityAuraFX;
import net.minecraft.client.particle.EntityBubbleFX;
import net.minecraft.client.particle.EntityCloudFX;
import net.minecraft.client.particle.EntityCrit2FX;
import net.minecraft.client.particle.EntityDropParticleFX;
import net.minecraft.client.particle.EntityEnchantmentTableParticleFX;
import net.minecraft.client.particle.EntityExplodeFX;
import net.minecraft.client.particle.EntityFX;
import net.minecraft.client.particle.EntityFishWakeFX;
import net.minecraft.client.particle.EntityFlameFX;
import net.minecraft.client.particle.EntityLavaFX;
import net.minecraft.client.particle.EntityPortalFX;
import net.minecraft.client.particle.EntityRainFX;
import net.minecraft.client.particle.EntityReddustFX;
import net.minecraft.client.particle.EntitySmokeFX;
import net.minecraft.client.particle.EntitySnowShovelFX;
import net.minecraft.client.particle.EntitySpellParticleFX;
import net.minecraft.client.particle.EntitySuspendFX;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.item.EntityTNTPrimed;
import net.minecraft.entity.item.EntityXPOrb;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Makes sparks and dropped items move the same way in every playback of a tick.
 */
@Mixin(value = {
    EntityAuraFX.class, EntityBubbleFX.class, EntityCloudFX.class, EntityCrit2FX.class, EntityDropParticleFX.class,
    EntityEnchantmentTableParticleFX.class, EntityExplodeFX.class, EntityFX.class, EntityFishWakeFX.class,
    EntityFlameFX.class, EntityLavaFX.class, EntityPortalFX.class, EntityRainFX.class, EntityReddustFX.class,
    EntitySmokeFX.class, EntitySnowShovelFX.class, EntitySpellParticleFX.class, EntitySuspendFX.class,
    EntityLivingBase.class, EntityItem.class, EntityTNTPrimed.class, EntityXPOrb.class
}, priority = 2000)
public abstract class ChanceMixin {
  @ModifyExpressionValue(method = "<init>*", remap = false, at = @At(value = "INVOKE", target = "Ljava/lang/Math;random()D", remap = false), require = 0)
  private static double play$sameEachTime(double random) {
    return ReplayState.scene ? PlayHooks.random() : random;
  }
}
