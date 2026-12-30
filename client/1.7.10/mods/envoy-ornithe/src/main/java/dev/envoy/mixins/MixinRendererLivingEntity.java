package dev.envoy.mixins;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.envoy.Envoy;
import net.minecraft.client.renderer.entity.RendererLivingEntity;
import net.minecraft.entity.EntityLivingBase;

@Mixin(RendererLivingEntity.class)
public abstract class MixinRendererLivingEntity {

    @Inject(method = "passSpecialRender(Lnet/minecraft/entity/EntityLivingBase;DDD)V", at = @At("HEAD"), cancellable = true, require = 0)
    private void envoy$replaceLivingName(EntityLivingBase entity, double x, double y, double z, CallbackInfo callback) {
        if (Envoy.onRenderName(entity, x, y, z)) callback.cancel();
    }

    @org.spongepowered.asm.mixin.injection.ModifyConstant(method = "passSpecialRender(Lnet/minecraft/entity/EntityLivingBase;DDD)V",
        constant = @org.spongepowered.asm.mixin.injection.Constant(floatValue = 64.0F), require = 1)
    private float envoy$serverNameRange(float original) {
        return dev.envoy.relay.RelayRules.nametagDistance(original);
    }
}
