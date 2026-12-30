package dev.envoy.mixins;

import dev.envoy.relay.RelayRules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.stream.GuiStreamOptions;
import net.minecraft.client.gui.stream.GuiStreamUnavailable;
import net.minecraft.client.renderer.RenderGlobal;
import org.lwjgl.input.Keyboard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class MixinRelayRules {
    @Redirect(method = "runTick", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/RenderGlobal;loadRenderers()V"), require = 1)
    private void envoy$respectChunkReloadRule(RenderGlobal renderer) {
        if (!RelayRules.chunkReloadBlocked()) renderer.loadRenderers();
    }

    @Inject(method = "dispatchKeypresses", at = @At("HEAD"), cancellable = true, require = 1)
    private void envoy$respectBroadcastKey(CallbackInfo callback) {
        if (RelayRules.broadcastingBlocked()
            && Keyboard.getEventKey() == Minecraft.getMinecraft().gameSettings.keyBindStreamStartStop.getKeyCode()) {
            callback.cancel();
        }
    }

    @Inject(method = "displayGuiScreen", at = @At("HEAD"), cancellable = true, require = 1)
    private void envoy$respectBroadcastScreen(GuiScreen screen, CallbackInfo callback) {
        if (RelayRules.broadcastingBlocked()
            && (screen instanceof GuiStreamOptions || screen instanceof GuiStreamUnavailable)) callback.cancel();
    }
}
