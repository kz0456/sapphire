package dev.fullbright.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.fullbright.DynamicLights;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ItemRenderer;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Lights the player's own hand near a moving light.
 */
@Mixin(ItemRenderer.class)
public abstract class ItemRendererMixin {
    @ModifyExpressionValue(method = "setLightMapFromPlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/WorldClient;getCombinedLight(Lnet/minecraft/util/BlockPos;I)I"), require = 0)
    private int fullbright$light(int light) {
        Entity player = Minecraft.getMinecraft().thePlayer;
        return DynamicLights.brighten(light, player.posX, player.posY, player.posZ);
    }
}
