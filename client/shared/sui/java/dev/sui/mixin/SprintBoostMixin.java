package dev.sui.mixin;

import dev.sapphire.replay.ReplayState;
import dev.sui.hud.module.PingModule;
import java.util.UUID;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.ai.attributes.AttributeModifier;
import net.minecraft.entity.ai.attributes.IAttributeInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Restores the sprint boost after a speed potion.
 *
 * <p>The server's new speed replaces the whole list of boosts, and is written before the server knows that the player
 * sprints again after drinking. The vanilla server then sends the list once more. Servers which leave out answers to
 * the player's own sprinting, such as Minemen, never do, so the boost would be missing until W is released. Changing
 * slots as the drink ends starts the sprint one round trip before the new speed arrives, where this happens nearly
 * every time.
 *
 * <p>This waits for servers that do answer. The wait is one round trip right after the sprint began, and {@link #SUI$WAIT}
 * ticks otherwise.
 */
@Mixin(EntityPlayerSP.class)
public abstract class SprintBoostMixin {
  @Unique private static final UUID SUI$SPRINT = UUID.fromString("662A6B8D-DA3E-4C1C-8813-96EA6097278D");
  @Unique private static final int SUI$WAIT = 8;
  @Unique private int sui$without, sui$sprinting, sui$until;

  @Inject(method = "onLivingUpdate", at = @At("HEAD"), require = 1)
  private void sui$sprintBoost(CallbackInfo ci) {
    EntityPlayerSP self = (EntityPlayerSP) (Object) this;
    if (!self.isSprinting() || ReplayState.active) {
      sui$without = sui$sprinting = 0;
      return;
    }
    sui$sprinting++;
    IAttributeInstance speed = self.getEntityAttribute(SharedMonsterAttributes.movementSpeed);
    if (speed.getModifier(SUI$SPRINT) != null) {
      sui$without = 0;
      return;
    }
    if (sui$without++ == 0) {
      int ping = PingModule.tabPing(), answer = ping <= 0 ? SUI$WAIT : Math.min(SUI$WAIT, (ping + 99) / 50);
      // this is what the server said before it knew of this sprint. its answer is due once the sprint is a round trip
      // old
      sui$until = sui$sprinting <= answer ? answer : sui$sprinting + SUI$WAIT - 1;
    }
    if (sui$sprinting > sui$until) {
      sui$without = 0;
      // the game's own boost, as added by setSprinting
      speed.applyModifier(new AttributeModifier(SUI$SPRINT, "Sprinting speed boost", 0.30000001192092896, 2).setSaved(false));
    }
  }
}
