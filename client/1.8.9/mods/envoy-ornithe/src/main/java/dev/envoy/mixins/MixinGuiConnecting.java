package dev.envoy.mixins;

import dev.envoy.relay.RelayBridge;
import dev.envoy.relay.RelayConnection;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.multiplayer.GuiConnecting;
import net.minecraft.network.NetworkManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GuiConnecting.class)
public abstract class MixinGuiConnecting {
    @Unique private RelayConnection.Attempt envoy$relayAttempt;

    @ModifyArg(
        method = "<init>(Lnet/minecraft/client/gui/GuiScreen;Lnet/minecraft/client/Minecraft;Lnet/minecraft/client/multiplayer/ServerData;)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ServerAddress;fromString(Ljava/lang/String;)Lnet/minecraft/client/multiplayer/ServerAddress;"),
        index = 0)
    private String envoy$captureServerListAddress(String address) {
        this.envoy$relayAttempt = RelayBridge.beginAttempt(address);
        return address;
    }

    @Inject(method = "connect", at = @At("HEAD"))
    private void envoy$captureDirectAddress(String host, int port, CallbackInfo callback) {
        if (this.envoy$relayAttempt == null) {
            this.envoy$relayAttempt = RelayBridge.beginAttempt(host + ":" + port);
        }
    }

    @Inject(method = "access$102", at = @At("RETURN"))
    private static void envoy$bindPlayManager(GuiConnecting screen, NetworkManager manager,
                                             CallbackInfoReturnable<NetworkManager> callback) {
        MixinGuiConnecting connecting = (MixinGuiConnecting) (Object) screen;
        RelayBridge.bind(connecting.envoy$relayAttempt, manager);
    }

    @Inject(method = "actionPerformed", at = @At("HEAD"))
    private void envoy$cancelPlayAttempt(GuiButton button, CallbackInfo callback) {
        if (button.id == 0) RelayBridge.cancelAttempt(this.envoy$relayAttempt);
    }
}
