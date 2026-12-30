package dev.sui.social;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import dev.sapphire.replay.HudValues;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayer;

/**
 * The players around with their badges and capes.
 *
 * <p>The renderer never starts a request. Entries expire even if a refresh fails.
 */
final class PresenceRoster {
  private final SapphireNet account;

  PresenceRoster(SapphireNet account) {
    this.account = account;
  }

  private static final int BATCH = 100;
  private static final long REFRESH = 12_000L;

  private static final class Entry {
    final SapphireNet.Info info;
    final long expires, refresh;

    Entry(SapphireNet.Info info, long sent, int seconds) {
      this.info = info;
      expires = sent + Math.max(0, Math.min(seconds, 45)) * 1000L;
      refresh = seconds > 0 ? Math.min(expires, sent + REFRESH) : sent + REFRESH;
    }
  }

  /**
   * The entries by profile UUID, or by the raw name for the player list of 1.7.10.
   */
  private volatile Map<Object, Entry> entries = new ConcurrentHashMap<>();
  private WeakReference<Object> world = new WeakReference<>(null);
  private volatile boolean busy;
  private volatile long next;

  void clear() {
    entries = new ConcurrentHashMap<>();
    next = 0;
  }

  SapphireNet.Info info(Object id) {
    Entry found = entries.get(id);
    return found != null && found.expires > System.currentTimeMillis() ? found.info : null;
  }

  private final StringBuilder badges = new StringBuilder();
  private String replayedText;
  private final Map<Object, SapphireNet.Info> replayed = new HashMap<>();

  /**
   * Record the players around who have a badge or a cape.
   */
  void record(Minecraft mc, boolean shown) {
    badges.setLength(0);
    if (shown && !entries.isEmpty()) for (Object player : mc.theWorld.playerEntities) {
      SapphireNet.Info info = player == mc.thePlayer ? null : info(((EntityPlayer) player).getUniqueID());
      if (info == null) continue;
      int before = badges.length();
      badges.append(info.uuid).append('\t').append(((EntityPlayer) player).getGameProfile().getName()).append('\t').append(info.rank)
          .append('\t').append(info.cape).append('\t').append(info.legacy).append('\n');
      if (badges.length() > HudValues.LONGEST_LIST) {
        badges.setLength(before);
        break;
      }
    }
    String told = HudValues.shown(HudValues.BADGES);
    if (badges.length() == 0) HudValues.show(HudValues.BADGES, null);
    else if (told == null || !told.contentEquals(badges)) HudValues.show(HudValues.BADGES, badges.toString());
  }

  /**
   * Returns what was recorded for a player in a replay, by UUID or name.
   *
   * <p>Nothing is requested for these players.
   */
  SapphireNet.Info replayed(Object id) {
    String text = HudValues.replayed(HudValues.BADGES);
    if (text != replayedText) {
      replayedText = text;
      replayed.clear();
      if (text != null) for (String line : text.split("\n")) {
        String[] f = line.split("\t", -1);
        if (f.length != 5) continue;
        SapphireNet.Info info = new SapphireNet.Info(f[0], f[1], f[2], f[3], f[4].equals("true"));
        replayed.put(f[1], info);
        try {
          replayed.put(UUID.fromString(f[0]), info);
        } catch (IllegalArgumentException damaged) {
          // it is only found by its name
        }
      }
    }
    return replayed.get(id);
  }

  void tick(Minecraft mc, Executor executor) {
    if (mc.theWorld != world.get()) {
      world = new WeakReference<Object>(mc.theWorld);
      clear();
    }
    long now = System.currentTimeMillis();
    if (mc.theWorld == null || busy || now < next) return;
    next = now + 1500;
    Set<Object> visible = new LinkedHashSet<>();
    for (Object player : mc.theWorld.playerEntities) {
      if (player instanceof EntityPlayer && player != mc.thePlayer) visible.add(((EntityPlayer) player).getUniqueID());
    }
    TabPlayers.collect(mc, visible);
    // replacing the map on a world change also discards replies that are still on their way for the previous world
    Map<Object, Entry> current = entries;
    current.keySet().retainAll(visible);
    List<Object> batch = new ArrayList<>(BATCH);
    for (Object key : visible) {
      Entry old = current.get(key);
      if (old == null || old.refresh <= now) batch.add(key);
      if (batch.size() == BATCH) break;
    }
    if (batch.isEmpty()) return;
    busy = true;
    executor.execute(() -> {
      try {
        lookup(batch, current);
      } catch (IOException | RuntimeException failure) {
        if (entries == current) next = System.currentTimeMillis() + 5000;
      } finally {
        busy = false;
      }
    });
  }

  private void lookup(List<Object> batch, Map<Object, Entry> current) throws IOException {
    JsonObject request = new JsonObject();
    JsonArray ids = new JsonArray(), names = new JsonArray();
    for (Object key : batch) (key instanceof UUID ? ids : names).add(new JsonPrimitive(key.toString()));
    request.add("uuids", ids);
    request.add("names", names);
    long sent = System.currentTimeMillis();
    JsonObject response = account.call("POST", "/v1/users", request);
    JsonObject users = response.getAsJsonObject("users");
    JsonObject active = response.getAsJsonObject("names");
    for (Object key : batch) {
      String id = key.toString();
      SapphireNet.Info info = null;
      JsonElement lifetime;
      if (key instanceof UUID) {
        JsonObject user = users.getAsJsonObject(id);
        lifetime = user == null ? null : user.get("ttl");
        if (user != null) info = new SapphireNet.Info(id, user.get("name").getAsString(),
            user.get("rank").getAsString(), user.get("cape").getAsString(), SapphireNet.flag(user, "legacy"));
      } else {
        JsonObject user = active.getAsJsonObject(id.toLowerCase(Locale.ROOT));
        lifetime = user == null ? null : user.get("ttl");
        if (user != null) info = new SapphireNet.Info("", id, user.get("rank").getAsString(), "", SapphireNet.flag(user, "legacy"));
      }
      current.put(key, new Entry(info, sent, lifetime == null ? 0 : lifetime.getAsInt()));
    }
  }
}
