package dev.envoy.mixins;

import dev.envoy.module.waypoint.WaypointChat;
import dev.sapphire.replay.ReplayState;
import net.minecraft.client.gui.GuiScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GuiScreen.class)
public abstract class WaypointChatClickMixin {
    @Inject(method = "sendChatMessage(Ljava/lang/String;Z)V", at = @At("HEAD"), cancellable = true)
    private void envoy$useWaypointLink(String message, boolean addToChat, CallbackInfo callback) {
        if (!ReplayState.active && WaypointChat.handle(message)) callback.cancel();
    }
}
