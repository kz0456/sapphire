package dev.envoy.mixins;

import dev.envoy.module.waypoint.WaypointChat;
import dev.envoy.module.waypoint.WaypointChatLink;
import net.minecraft.client.gui.GuiNewChat;
import net.minecraft.util.IChatComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(GuiNewChat.class)
public abstract class WaypointChatMessageMixin {
    @ModifyVariable(method = "printChatMessageWithOptionalDeletion", at = @At("HEAD"), argsOnly = true)
    private IChatComponent envoy$waypointLink(IChatComponent message) {
        if (message == null) return null;
        String link = WaypointChat.link(message.getUnformattedText());
        return link == null ? message : WaypointChatLink.append(message, link);
    }
}
