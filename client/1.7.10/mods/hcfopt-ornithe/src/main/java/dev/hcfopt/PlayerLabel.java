package dev.hcfopt;

import net.minecraft.client.entity.EntityOtherPlayerMP;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.scoreboard.ScorePlayerTeam;
import net.minecraft.scoreboard.Team;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.IChatComponent;

/**
 * The player's text for the label renderer, without chat's clickable /msg command.
 */
public final class PlayerLabel {
    public interface Owner {
        PlayerLabel hcfopt$playerLabel();
    }

    private String name, prefix, suffix;
    private ChatComponentText label;

    public static IChatComponent forRender(EntityLivingBase entity) {
        if (entity.getClass() != EntityOtherPlayerMP.class || !(entity instanceof Owner)) {
            return entity.getFormattedCommandSenderName();
        }
        return ((Owner) entity).hcfopt$playerLabel().current((EntityOtherPlayerMP) entity);
    }

    IChatComponent current(EntityOtherPlayerMP player) {
        Team team = player.getTeam();
        if (team != null && team.getClass() != ScorePlayerTeam.class) return player.getFormattedCommandSenderName();
        ScorePlayerTeam vanilla = (ScorePlayerTeam) team;
        String playerName = player.getCommandSenderName();
        String before = vanilla == null ? "" : vanilla.getColorPrefix();
        String after = vanilla == null ? "" : vanilla.getColorSuffix();
        // these strings are all the inputs of vanilla's formatPlayerName
        // they are read on every draw, as a team can change its rank or colors in place
        if (label == null || playerName != name || before != prefix || after != suffix) {
            label = new ChatComponentText(ScorePlayerTeam.formatPlayerName(vanilla, playerName));
            name = playerName;
            prefix = before;
            suffix = after;
        }
        return label;
    }
}
