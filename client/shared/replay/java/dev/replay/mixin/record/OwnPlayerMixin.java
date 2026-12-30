package dev.replay.mixin.record;

import dev.replay.record.RecordHooks;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityPlayerSP.class)
public abstract class OwnPlayerMixin {
  /**
   * Records the player's own sounds, such as steps, bites, landing and being hurt.
   *
   * <p>The server sends these to everybody except the player who makes them.
   */
  @Inject(method = "playSound", at = @At("HEAD"))
  private void record$sound(String name, float volume, float pitch, CallbackInfo ci) {
    EntityPlayerSP self = (EntityPlayerSP) (Object) this;
    RecordHooks.ownSound(name, self.posX, self.posY, self.posZ, volume, pitch);
  }

  @Inject(method = "onCriticalHit", at = @At("HEAD"))
  private void record$critical(Entity entity, CallbackInfo ci) {
    RecordHooks.critical(entity.getEntityId(), 4);
  }

  @Inject(method = "onEnchantmentCritical", at = @At("HEAD"))
  private void record$enchanted(Entity entity, CallbackInfo ci) {
    RecordHooks.critical(entity.getEntityId(), 5);
  }
}
