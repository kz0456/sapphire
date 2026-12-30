package dev.envoy.mixins;

import dev.envoy.relay.RelayRules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.client.gui.GuiScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(EntityPlayerSP.class)
public abstract class MixinRelayPortal {
    @Redirect(method = "onLivingUpdate", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/Minecraft;displayGuiScreen(Lnet/minecraft/client/gui/GuiScreen;)V"), require = 1)
    private void envoy$allowPortalChat(Minecraft client, GuiScreen screen) {
        if (screen == null && client.currentScreen instanceof GuiChat && RelayRules.antiPortalTraps()) return;
        client.displayGuiScreen(screen);
    }
}
