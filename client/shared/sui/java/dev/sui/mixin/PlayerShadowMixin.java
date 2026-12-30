package dev.sui.mixin;

import dev.sui.hud.PlayerShadow;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Keeps the shadow of a player under their feet without moving the player or the camera.
 */
@Mixin(Render.class)
public abstract class PlayerShadowMixin {
  // the UV center and the block search are offset equally, as the shadow would otherwise slide off its block
  @ModifyVariable(method = "renderShadow",
      at = @At(value = "FIELD", target = "Lnet/minecraft/client/renderer/entity/Render;shadowSize:F", ordinal = 0),
      argsOnly = true, ordinal = 0, require = 1)
  private double sui$shadowX(double value, Entity entity, double x, double y, double z, float alpha, float partial) {
    return value + PlayerShadow.offset(entity, partial, true);
  }

  @ModifyVariable(method = "renderShadow",
      at = @At(value = "FIELD", target = "Lnet/minecraft/client/renderer/entity/Render;shadowSize:F", ordinal = 0),
      argsOnly = true, ordinal = 2, require = 1)
  private double sui$shadowZ(double value, Entity entity, double x, double y, double z, float alpha, float partial) {
    return value + PlayerShadow.offset(entity, partial, false);
  }

  @ModifyVariable(method = "renderShadow", at = @At("STORE"), ordinal = 3, require = 1)
  private double sui$shadowWorldX(double value, Entity entity, double x, double y, double z, float alpha, float partial) {
    return value + PlayerShadow.offset(entity, partial, true);
  }

  @ModifyVariable(method = "renderShadow", at = @At("STORE"), ordinal = 5, require = 1)
  private double sui$shadowWorldZ(double value, Entity entity, double x, double y, double z, float alpha, float partial) {
    return value + PlayerShadow.offset(entity, partial, false);
  }
}
