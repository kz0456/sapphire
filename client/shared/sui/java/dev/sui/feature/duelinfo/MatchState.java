package dev.sui.feature.duelinfo;

import java.lang.ref.WeakReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.NetHandlerPlayClient;

/**
 * Tracks a Minemen match as announced by its chat.
 *
 * <p>The messages are "Ranked Match" or "Unranked Match" when it is found (the countdown follows, and a duel says its mode
 * instead, like "No Debuff Duel"), "● Opponent: name", "Match started!", then "name was killed by name!", "name
 * forfeited.", "Winner: ..." or "Match Results" when it ends. A kill without "FINAL KILL" only ends a round.
 *
 * <p>Only server lines are considered: a player's chat always starts with their name and a colon, which none of these
 * patterns allow.
 *
 * <p>A match also ends with its connection, and once started, with its world. Queueing again ("Searching for match...") or
 * a new match being found ends whatever fight was still counted, so one never carries into the next.
 */
public final class MatchState {
  private static final Pattern OPPONENT = Pattern.compile("^● Opponent: (\\w{1,16})\\b.*");
  private static final Pattern KILLED = Pattern.compile("^(\\w{1,16}) was killed by (\\w{1,16})!.*");
  private static final Pattern FORFEITED = Pattern.compile("^(\\w{1,16}) forfeited\\.");
  private static final Pattern FORMAT = Pattern.compile("§.");

  private static String nextOpponent;
  private static boolean inMatch, ranked, started;
  private static WeakReference<Object> matchConnection = new WeakReference<>(null), matchWorld = new WeakReference<>(null);

  private MatchState() {}

  /**
   * Whether this is a ranked match. This is set from the moment it is found (including its countdown) until it ends.
   */
  public static boolean rankedMatch() {
    if (!inMatch || !ranked) return false;
    Minecraft mc = Minecraft.getMinecraft();
    if (mc == null || mc.theWorld == null || connection(mc) != matchConnection.get()) return false;
    return !started || mc.theWorld == matchWorld.get();
  }

  /**
   * Handles a chat line from a Minemen connection.
   */
  static void line(String raw, DuelTracker tracker) {
    String text = FORMAT.matcher(raw).replaceAll("").trim();
    Minecraft mc = Minecraft.getMinecraft();
    if (text.equals("Searching for match...")) {
      if (tracker != null) tracker.nextMatch();
      return;
    }
    if (text.equals("Ranked Match") || text.equals("Unranked Match")) {
      if (tracker != null) tracker.nextMatch();
      inMatch = true;
      started = false;
      ranked = text.startsWith("Ranked");
      matchConnection = new WeakReference<>(connection(mc));
      nextOpponent = null;
      return;
    }
    Matcher opponent = OPPONENT.matcher(text);
    if (opponent.matches()) {
      // every match names its opponent once before the countdown, including duels and rematches. rounds do not.
      if (tracker != null) tracker.nextMatch();
      nextOpponent = opponent.group(1);
      return;
    }
    if (text.equals("Match started!")) {
      if (!inMatch) {
        // the "match found" line was missed, so treat it as an unranked match.
        inMatch = true;
        ranked = false;
        matchConnection = new WeakReference<>(connection(mc));
      }
      started = true;
      matchWorld = new WeakReference<>(mc == null ? null : mc.theWorld);
      if (tracker != null) tracker.matchStarted(nextOpponent);
      return;
    }
    Matcher forfeited = FORFEITED.matcher(text);
    if (forfeited.matches()) {
      if (tracker != null) tracker.forfeited(forfeited.group(1));
      return;
    }
    boolean killed = KILLED.matcher(text).matches();
    if (killed && !text.contains("FINAL KILL")) {
      // a round of the match is over, not the match. the next round starts with "Match started!" again.
      if (tracker != null) tracker.roundEnded();
      return;
    }
    if (killed || text.startsWith("Winner: ") || text.startsWith("Match Results")) {
      // end the count even when the match's start was missed, as it was counted from the first hit then.
      inMatch = false;
      ranked = false;
      started = false;
      if (tracker != null) tracker.matchEnded();
    }
  }

  /**
   * Handles a chat line from any other server. This covers how MineHQ's practice says a match is found and over.
   */
  static void otherLine(String raw, DuelTracker tracker) {
    String text = FORMAT.matcher(raw).replaceAll("").trim();
    if (text.equals("Match » Match ended.")) tracker.matchEnded();
    else if (text.startsWith("Match » Map: ")) tracker.nextMatch();
  }

  private static Object connection(Minecraft mc) {
    NetHandlerPlayClient handler = mc == null ? null : mc.getNetHandler();
    return handler == null ? null : handler.getNetworkManager();
  }
}
