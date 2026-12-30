package dev.envoy.module.waypoint;

import dev.sapphire.text.T;
import net.minecraft.event.ClickEvent;
import net.minecraft.event.ClickEvent$Action;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.IChatComponent;

public final class WaypointChatLink {
    private WaypointChatLink() { }

    public static IChatComponent append(IChatComponent message, String action) {
        for (Object part : message) {
            ClickEvent click = ((IChatComponent) part).getChatStyle().getChatClickEvent();
            if (click != null && action.equals(click.getValue())) return message;
        }
        IChatComponent link = new ChatComponentText(" [" + T.t("Create waypoint") + "]");
        link.getChatStyle().setColor(EnumChatFormatting.AQUA)
            .setChatClickEvent(new ClickEvent(ClickEvent$Action.RUN_COMMAND, action));
        return message.createCopy().appendSibling(link);
    }
}
