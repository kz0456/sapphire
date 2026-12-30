package dev.envoy.mixins;

import dev.envoy.module.waypoint.WaypointChat;
import dev.sapphire.replay.ReplayState;
import net.minecraft.client.gui.GuiChat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GuiChat.class)
public abstract class WaypointChatClickMixin {
    @Inject(method = "submitChatMessage", at = @At("HEAD"), cancellable = true)
    private void envoy$useWaypointLink(String message, CallbackInfo callback) {
        if (!ReplayState.active && WaypointChat.handle(message)) callback.cancel();
    }
}
