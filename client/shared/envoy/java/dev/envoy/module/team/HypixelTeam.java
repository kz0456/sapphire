package dev.envoy.module.team;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.scoreboard.Score;
import net.minecraft.scoreboard.ScoreObjective;
import net.minecraft.scoreboard.ScorePlayerTeam;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.util.EnumChatFormatting;

/**
 * Chooses where the markers come from for the current Hypixel game, and reads its player list.
 */
public final class HypixelTeam {
    public enum Mode { UNKNOWN, DISABLED, PARTY, TEAM }

    private static final Set<String> NO_MARKERS = new HashSet<>(Arrays.asList(
        "ARENA", "ARCADE", "BATTLEGROUND", "BEDWARS", "BUILD_BATTLE", "DUELS", "GINGERBREAD", "HOUSING",
        "LEGACY", "MCGO", "MURDER_MYSTERY", "PAINTBALL", "PIT", "PROTOTYPE", "QUAKECRAFT", "SKYWARS",
        "SPEED_UHC", "SUPER_SMASH", "SURVIVAL_GAMES", "TNTGAMES", "TRUE_COMBAT", "UHC", "VAMPIREZ",
        "WALLS", "WALLS3", "WOOL_GAMES"));

    private HypixelTeam() { }

    public static boolean server(String address) {
        if (address == null) return false;
        int port = address.indexOf(':');
        String host = (port < 0 ? address : address.substring(0, port)).toLowerCase(Locale.ROOT);
        return host.equals("hypixel.net") || host.endsWith(".hypixel.net") || host.equals("hypixel.net.") || host.endsWith(".hypixel.net.");
    }

    public static Mode location(String text) {
        if (!text.startsWith("{") || text.length() > 4096) return Mode.UNKNOWN;
        try {
            JsonElement value = new JsonParser().parse(text);
            if (!value.isJsonObject()) return Mode.UNKNOWN;
            JsonObject location = value.getAsJsonObject();
            String server = string(location, "server");
            if (server.isEmpty()) return Mode.UNKNOWN;
            if (!string(location, "lobbyname").isEmpty()) return Mode.PARTY;
            String game = string(location, "gametype");
            if (game.isEmpty()) return Mode.UNKNOWN;
            if (NO_MARKERS.contains(game)) return Mode.DISABLED;
            if (game.equals("SKYBLOCK") || game.equals("SMP") || string(location, "mode").isEmpty()) return Mode.PARTY;
            return Mode.TEAM;
        } catch (RuntimeException malformed) {
            return Mode.UNKNOWN;
        }
    }

    private static String string(JsonObject object, String key) {
        JsonElement value = object.get(key);
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString() ? value.getAsString() : "";
    }

    public static boolean activeMatch(Scoreboard board) {
        ScoreObjective sidebar = board.getObjectiveInDisplaySlot(1);
        if (sidebar == null) return false;
        for (Object entry : board.getSortedScores(sidebar)) {
            Score score = (Score) entry;
            String key = score.getPlayerName();
            String line = EnumChatFormatting.getTextWithoutFormattingCodes(ScorePlayerTeam.formatPlayerName(board.getPlayersTeam(key), key));
            if (line != null && (line.startsWith("Waiting...") || line.startsWith("Starting in "))) return false;
        }
        return true;
    }

    public static Set<String> members(String self, Map<String, String> names) {
        int own = firstStyle(names.get(self));
        if (own == 0) return Collections.emptySet();
        Set<String> matches = new HashSet<>();
        boolean otherTeam = false;
        for (Map.Entry<String, String> entry : names.entrySet()) {
            if (self.equals(entry.getKey())) continue;
            int style = firstStyle(entry.getValue());
            if (style == 0) continue;
            if (style == own) matches.add(entry.getKey());
            else otherTeam = true;
        }
        return otherTeam ? matches : Collections.<String>emptySet();
    }

    private static int firstStyle(String text) {
        if (text == null) return 0;
        int color = 0, decorations = 0;
        for (int i = 0; i < text.length(); i++) {
            char symbol = text.charAt(i);
            if (symbol == '§' && i + 1 < text.length()) {
                char code = Character.toLowerCase(text.charAt(++i));
                int digit = Character.digit(code, 16);
                if (digit >= 0 || code == 'r') {
                    color = digit + 1;
                    decorations = 0;
                } else if (code >= 'k' && code <= 'o') {
                    decorations |= 1 << (code - 'k');
                }
            } else if (color != 0 && !Character.isWhitespace(symbol)) {
                return color | decorations << 5;
            }
        }
        return 0;
    }
}
