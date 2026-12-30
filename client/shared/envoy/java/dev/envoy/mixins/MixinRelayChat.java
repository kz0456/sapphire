package dev.envoy.mixins;

import dev.envoy.relay.RelayRules;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.client.gui.GuiTextField;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GuiChat.class)
public abstract class MixinRelayChat {
    @Shadow protected GuiTextField inputField;

    @Inject(method = "initGui", at = @At("RETURN"), require = 1)
    private void envoy$applyChatLength(CallbackInfo callback) {
        if (inputField != null) inputField.setMaxStringLength(RelayRules.chatLength(inputField.getMaxStringLength()));
    }
}
