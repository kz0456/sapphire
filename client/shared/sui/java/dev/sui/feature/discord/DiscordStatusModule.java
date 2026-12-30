package dev.sui.feature.discord;

import dev.sapphire.text.T;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.sapphire.replay.ReplayState;
import dev.sui.Sui;
import dev.sui.Release;
import dev.sui.feature.FeatureModule;
import dev.sui.feature.Features;
import dev.sui.feature.online.SapphireOnlineModule;
import dev.sui.hud.Setting;
import dev.sui.social.DiscordIpc;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;

public final class DiscordStatusModule extends FeatureModule implements Features.Synced {
  public static final String APP_ID = System.getProperty("sapphire.discordAppId", Release.DISCORD_APP_ID);
  private static final String SITE = "https://sapphireclient.com";
  private static final String INVITE = "https://discord.gg/gsCW2d9S3T";
  private static final String LOGO = SITE + "/apple-touch-icon.png";
  private static final boolean RENDER_GAME = Boolean.getBoolean("sapphire.warmup");
  private static final long GAME_START = System.currentTimeMillis() / 1000L;
  private static final long UPDATE_DELAY = TimeUnit.SECONDS.toNanos(5);
  private static final long RETRY_DELAY = TimeUnit.SECONDS.toNanos(5);
  private static final long PING_INTERVAL = TimeUnit.SECONDS.toNanos(10);

  public final Setting.Toggle server = add(new Setting.Toggle("Show server", false,
      "Show the current server on Discord. Streamer mode hides the server address."));
  public final Setting.Toggle showVersion = add(new Setting.Toggle("Show version", true,
      "Show the Minecraft version on Discord."));
  public final Setting.Toggle button = add(new Setting.Toggle("Show buttons", true,
      "Show Website and Discord buttons on your Discord status."));

  private static volatile JsonObject wanted;
  private static Thread worker;
  private String place = "";
  private long placeSince = GAME_START;
  private long nextSync = System.nanoTime();

  public DiscordStatusModule() { super("Discord Status", true); }
  @Override public String category() { return "UTILITY"; }

  @Override public void sync() {
    try {
      if (APP_ID.isEmpty() || RENDER_GAME) return;
      if (!enabled()) {
        wanted = null;
        return;
      }
      long now = System.nanoTime();
      if (wanted != null && now - nextSync < 0) return;
      wanted = activity(Minecraft.getMinecraft());
      nextSync = now + TimeUnit.SECONDS.toNanos(1);
      if (worker == null) start();
    } catch (Throwable error) {
      Sui.reportOnce("discord status", error);
    }
  }

  private JsonObject activity(Minecraft mc) {
    String where, details;
    if (ReplayState.active) {
      where = "replay";
      details = T.t("Watching a replay");
    } else if (mc.theWorld == null) {
      where = "menu";
      details = T.t("In the menus");
    } else if (mc.isSingleplayer()) {
      where = "single";
      details = T.t("Playing singleplayer");
    } else {
      ServerData data = mc.getCurrentServerData();
      String address = data == null || data.serverIP == null ? "" : data.serverIP.trim().toLowerCase(Locale.ROOT);
      boolean hide = !server.get() || SapphireOnlineModule.streamerMode() || address.isEmpty();
      where = "mp:" + address;
      details = hide ? T.t("Playing multiplayer") : T.f("Playing on %s", shorten(address));
    }
    if (!where.equals(place)) {
      place = where;
      placeSince = where.equals("menu") ? GAME_START : System.currentTimeMillis() / 1000L;
    }

    JsonObject activity = new JsonObject();
    activity.addProperty("details", details);
    if (showVersion.get()) {
      FabricLoader loader = FabricLoader.getInstance();
      String version = loader.getModContainer("minecraft")
          .map(m -> m.getMetadata().getVersion().getFriendlyString()).orElse("");
      if (!version.isEmpty()) {
        activity.addProperty("state", "Minecraft " + version);
      }
    }

    JsonObject assets = new JsonObject();
    assets.addProperty("large_image", LOGO);
    assets.addProperty("large_text", "Sapphire");
    activity.add("assets", assets);

    JsonObject time = new JsonObject();
    time.addProperty("start", placeSince);
    activity.add("timestamps", time);

    if (button.get()) {
      JsonArray buttons = new JsonArray();
      buttons.add(link(T.t("Website"), SITE));
      // Discord shows two buttons at most.
      buttons.add(link("Discord", INVITE));
      activity.add("buttons", buttons);
    }
    return activity;
  }

  private static JsonObject link(String label, String url) {
    JsonObject o = new JsonObject();
    o.addProperty("label", label);
    o.addProperty("url", url);
    return o;
  }

  private static String shorten(String address) {
    String s = address.endsWith(":25565") ? address.substring(0, address.length() - 6) : address;
    return s.length() > 60 ? s.substring(0, 60) : s;
  }

  private static synchronized void start() {
    if (worker != null) return;
    worker = new Thread(DiscordStatusModule::run, "Sapphire Discord status");
    worker.setDaemon(true);
    worker.start();
  }

  private static void run() {
    DiscordIpc ipc = null;
    JsonObject shown = null;
    long nextTry = System.nanoTime();
    long lastSet = nextTry;
    long lastContact = nextTry;
    long pid = DiscordIpc.pid();
    try {
      while (true) {
        Thread.sleep(1000L);
        long now = System.nanoTime();
        JsonObject activity = wanted;
        if (ipc == null) {
          if (activity == null || now - nextTry < 0) continue;
          ipc = DiscordIpc.open(APP_ID);
          if (ipc == null) {
            nextTry = now + RETRY_DELAY;
            continue;
          }
          shown = null;
          lastSet = now - UPDATE_DELAY;
        }
        try {
          if (activity == null) {
            ipc.setActivity(null, pid);
            ipc.close();
            ipc = null;
          } else if (!Objects.equals(activity, shown) && now - lastSet >= UPDATE_DELAY) {
            ipc.setActivity(activity, pid);
            shown = activity;
            lastSet = now;
            lastContact = now;
          } else if (now - lastContact >= PING_INTERVAL) {
            ipc.ping();
            lastContact = now;
          }
        } catch (Exception lost) {
          if (lost instanceof DiscordIpc.ActivityRejected) Sui.reportOnce("discord status", lost);
          ipc.close();
          ipc = null;
          nextTry = now + RETRY_DELAY;
        }
      }
    } catch (InterruptedException stop) {
      Thread.currentThread().interrupt();
    } finally {
      if (ipc != null) ipc.close();
    }
  }
}
