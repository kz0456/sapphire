package dev.sui.mixin;

import dev.sui.feature.hitboxes.HitboxesModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.RenderManager;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Flips the module's toggle when F3+B is pressed.
 *
 * <p>1.7.10 writes the static debug box flag directly, and that write is dropped while the module is on.
 */
@Mixin(Minecraft.class)
public abstract class HitboxesMinecraftMixin {
  @Redirect(method = "runTick",
      at = @At(value = "FIELD", target = "Lnet/minecraft/client/renderer/entity/RenderManager;debugBoundingBox:Z",
          opcode = Opcodes.PUTSTATIC),
      require = 0)
  private void sui$hitboxDebugKey(boolean show) {
    if (HitboxesModule.takeDebugKey()) return;
    RenderManager.debugBoundingBox = show;
  }
}
