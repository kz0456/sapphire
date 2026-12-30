package dev.envoy.module.team;

import dev.envoy.EnvoySettings;
import dev.sapphire.replay.ReplayState;
import java.lang.ref.WeakReference;
import java.util.Collections;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.network.NetworkManager;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.IChatComponent;

/**
 * Tracks the Hypixel party of the current connection with the regular commands of the server.
 */
public final class HypixelTeamClient {
    private static final int REPLY_TICKS = 100;
    private static final String PARTY_DIVIDER = "-----------------------------------------------------";
    private static final HypixelParty PARTY = new HypixelParty();
    private static NetHandlerPlayClient connection;
    private static WeakReference<WorldClient> world = new WeakReference<>(null);
    private static HypixelTeam.Mode mode = HypixelTeam.Mode.UNKNOWN;
    private static int tick, partyQuery, locationQuery, partyUntil, partyDividers, locationUntil, lastLocationQuery;

    /**
     * The names stored in a recording, for a replay.
     */
    private static Set<String> replayedMatch = Collections.emptySet(), replayedParty = Collections.emptySet();
    private static Set<String> match = Collections.emptySet();

    private HypixelTeamClient() { }

    /**
     * Returns the team of the match, for which markers are drawn.
     */
    public static Set<String> matchTeam(Set<String> names) { return match = names; }

    public static boolean isMatchMember(String name) { return match.contains(name); }

    public static Set<String> replayedMatch() { return replayedMatch; }

    public static void replay(Set<String> team, Set<String> party) {
        replayedMatch = team;
        replayedParty = party;
    }

    public static void tick() {
        Minecraft game = Minecraft.getMinecraft();
        if (!updateConnection(game) || game.thePlayer == null || game.theWorld == null) return;
        ++tick;
        if (world.get() != game.theWorld) {
            world = new WeakReference<>(game.theWorld);
            refreshLocation();
        }
        if (partyQuery != 0 && tick >= partyQuery) {
            partyQuery = 0;
            partyUntil = tick + REPLY_TICKS;
            partyDividers = 2;
            game.thePlayer.sendChatMessage("/party list");
        } else if (locationQuery != 0 && tick >= locationQuery) {
            locationQuery = 0;
            locationUntil = tick + REPLY_TICKS;
            lastLocationQuery = tick;
            game.thePlayer.sendChatMessage("/locraw");
        }
    }

    public static void transferred(NetworkManager manager) {
        if (connection != null && connection.getNetworkManager() == manager) refreshLocation();
    }

    public static void disconnect() {
        if (connection == null) return;
        connection = null;
        world.clear();
        PARTY.clear();
        mode = HypixelTeam.Mode.UNKNOWN;
        tick = partyQuery = locationQuery = partyUntil = partyDividers = locationUntil = lastLocationQuery = 0;
    }

    public static boolean chat(NetHandlerPlayClient source, IChatComponent message, boolean actionBar) {
        Minecraft game = Minecraft.getMinecraft();
        if (source != game.getNetHandler() || message == null || !updateConnection(game)) return false;
        String text = EnumChatFormatting.getTextWithoutFormattingCodes(message.getUnformattedText());
        if (text == null || text.length() > 4096) return false;
        text = text.trim();
        boolean requestedLocation = locationUntil > tick;
        if (actionBar || requestedLocation) {
            HypixelTeam.Mode reported = HypixelTeam.location(text);
            if (reported != HypixelTeam.Mode.UNKNOWN) {
                mode = reported;
                locationUntil = 0;
                locationQuery = 0;
                return requestedLocation;
            }
        }
        if (actionBar) return false;
        boolean requestedParty = partyUntil > tick;
        if (requestedParty && PARTY_DIVIDER.equals(text) && message.getFormattedText().contains("§9")) {
            if (--partyDividers == 0) partyUntil = 0;
            return true;
        }
        boolean rosterLine = PARTY.accept(text, game.getSession().getUsername());
        return rosterLine && requestedParty;
    }

    public static boolean hasPartyMembers() {
        return ReplayState.active ? !replayedParty.isEmpty() : mode == HypixelTeam.Mode.PARTY && !PARTY.isEmpty();
    }

    public static boolean isPartyMember(String name) {
        return ReplayState.active ? replayedParty.contains(name) : mode == HypixelTeam.Mode.PARTY && PARTY.contains(name);
    }

    public static boolean useMatchTeams() { return mode == HypixelTeam.Mode.TEAM; }

    private static void refreshLocation() {
        mode = HypixelTeam.Mode.UNKNOWN;
        locationUntil = 0;
        locationQuery = Math.max(tick + 50, lastLocationQuery + REPLY_TICKS);
    }

    private static boolean updateConnection(Minecraft game) {
        ServerData server = game.getCurrentServerData();
        NetHandlerPlayClient current = game.getNetHandler();
        if (!EnvoySettings.teamView || !EnvoySettings.teamViewHypixel || server == null || !HypixelTeam.server(server.serverIP)
                || current == null || current.getNetworkManager().isLocalChannel() || !current.getNetworkManager().isChannelOpen()) {
            disconnect();
            return false;
        }
        if (current != connection) {
            disconnect();
            connection = current;
            lastLocationQuery = -REPLY_TICKS;
            partyQuery = 15;
        }
        return true;
    }
}
