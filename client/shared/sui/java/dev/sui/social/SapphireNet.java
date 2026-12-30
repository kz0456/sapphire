package dev.sui.social;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.sapphire.replay.ReplayState;
import dev.sui.Sui;
import dev.sui.extra.Extras;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Session;

public final class SapphireNet {
  public static final String DEFAULT_API = "https://sapphireclient.com/api";

  /**
   * What is known about a Sapphire user.
   */
  public static final class Info {
    public final String uuid, name, rank, cape;

    /**
     * Whether this is a legacy player, whose badge burns.
     */
    public final boolean legacy;

    Info(String uuid, String name, String rank, String cape, boolean legacy) {
      this.uuid = uuid;
      this.name = name;
      this.rank = rank;
      this.cape = cape;
      this.legacy = legacy;
    }
  }

  /**
   * A cape in the catalog of the account.
   */
  public static final class CapeEntry {
    public final String id, name, kind;
    public final boolean owned, animated;

    CapeEntry(JsonObject o) {
      id = str(o, "id");
      name = str(o, "name");
      kind = str(o, "kind");
      owned = o.has("owned") && o.get("owned").getAsBoolean();
      animated = o.has("animated") && o.get("animated").getAsBoolean();
    }
  }

  private static final ExecutorService worker = Executors.newSingleThreadExecutor(new ThreadFactory() {
    @Override public Thread newThread(Runnable r) {
      Thread t = new Thread(r, "sapphire-net");
      t.setDaemon(true);
      return t;
    }
  });

  /**
   * The state of the current account.
   *
   * <p>A reply for a previous account must never change that of the new one.
   */
  private static volatile SapphireNet current = new SapphireNet();
  private static volatile String apiBase;
  private final PresenceRoster roster = new PresenceRoster(this);
  private volatile UUID selfUuid;
  private volatile long selfUntil;
  private volatile String token;
  private volatile Info self;
  private volatile String status = "Not connected";

  /**
   * Whether the service refused a sign-in after Mojang refused the login token of this account, which means that it is
   * an offline account.
   */
  private volatile boolean needsMicrosoft;

  /**
   * Whether the last {@code mojangProof} found no usable Minecraft login, because there was no token or Mojang answered
   * 401 or 403.
   */
  private volatile boolean loginRefused;
  private volatile String lastAction = "";
  private volatile List<CapeEntry> capeCatalog = Collections.emptyList();
  private volatile String capeSelected = "";
  private volatile boolean capesLoaded, busyCapes;

  private volatile long nextSession, nextHeartbeat;

  /**
   * How often the service wants to hear that the player is still online, as told at the sign-in.
   */
  private volatile long heartbeatMs = 30_000L;
  private long backoff = 10_000L;
  private volatile boolean signingIn, busyHeartbeat;

  /**
   * The client ID of the launcher, which is only set once the player copied it from the About page.
   */
  private static final String CLIENT_ID = System.getenv("SAPPHIRE_CLIENT_ID");

  private SapphireNet() {}

  public static void accountChanged() { current = new SapphireNet(); }

  public static Info self() { return current.self; }

  /**
   * Returns the token for Sapphire's own API, or null if not signed in.
   *
   * <p>Uploads of screenshots contain it. It must never be logged.
   */
  public static String token() { return current.token; }
  public static boolean connected() { return current.token != null; }

  /**
   * Whether a Microsoft account is needed because Mojang refused the login of the current one.
   */
  public static boolean needsMicrosoftAccount() { return current.needsMicrosoft; }
  public static String status() { return current.status; }
  public static String lastAction() { return current.lastAction; }
  public static String api() { return api0(); }

  public static Info info(UUID id) { return current.lookup(id); }

  private Info lookup(UUID id) {
    if (id == null) return null;
    if (token != null && id.equals(selfUuid)) return System.currentTimeMillis() < selfUntil ? self : null;
    return ReplayState.active ? roster.replayed(id) : token == null ? null : roster.info(id);
  }

  /**
   * Invoked once per tick during a recording.
   */
  public static void record(boolean shown) {
    Minecraft mc = Minecraft.getMinecraft();
    if (mc.theWorld != null) current.roster.record(mc, shown && current.token != null);
  }

  public static Info named(String name) { return current.lookup(name); }

  private Info lookup(String name) {
    if (name == null) return null;
    Info me = self;
    if (token != null && me != null && me.name.equalsIgnoreCase(name)) return System.currentTimeMillis() < selfUntil ? me : null;
    return ReplayState.active ? roster.replayed(name) : token == null ? null : roster.info(name);
  }

  public static List<CapeEntry> capes() { return current.capeCatalog; }

  /**
   * Returns the ID of the chosen cape, "none" for no cape, or an empty string for the cape of the rank.
   */
  public static String selectedCape() { return current.capeSelected; }
  public static boolean capesLoaded() { return current.capesLoaded; }

  /**
   * Ask the service for the capes of this account and which one is worn.
   *
   * <p>The cape screen calls this when it opens.
   */
  public static void refreshCapes() { current.loadCapes(); }

  private void loadCapes() {
    if (token == null || busyCapes) return;
    busyCapes = true;
    worker.execute(new Runnable() {
      @Override public void run() {
        try {
          JsonObject reply = call("GET", "/v1/capes", null);
          List<CapeEntry> list = new ArrayList<CapeEntry>();
          JsonArray array = reply.getAsJsonArray("capes");
          if (array != null) for (JsonElement e : array) list.add(new CapeEntry(e.getAsJsonObject()));
          capeSelected = str(reply, "selected");
          capeCatalog = list;
          capesLoaded = true;
        } catch (Exception ignored) {
          // the screen keeps what it had
        } finally {
          busyCapes = false;
        }
      }
    });
  }

  /**
   * Wear a cape on this account.
   *
   * <p>Other players see it within a minute.
   * @param id The ID of the cape, "none" for no cape, or an empty string for the cape of the rank.
   */
  public static void equipCape(String id) { current.wearCape(id); }

  private void wearCape(final String id) {
    final String previous = capeSelected;
    // show it at once, and restore the old one if the service refuses
    capeSelected = id;
    lastAction = "...";
    worker.execute(new Runnable() {
      @Override public void run() {
        try {
          JsonObject body = new JsonObject();
          body.addProperty("id", id);
          JsonObject reply = call("POST", "/v1/cape", body);
          Info me = self;
          if (me != null) self = new Info(me.uuid, me.name, me.rank, str(reply, "cape"), me.legacy);
          lastAction = "none".equals(id) ? "Cape removed" : "Cape changed";
        } catch (ApiException e) {
          capeSelected = previous;
          lastAction = e.getMessage();
        } catch (Exception e) {
          capeSelected = previous;
          lastAction = "Could not reach Sapphire";
        }
      }
    });
  }

  /**
   * Invoked every tick.
   *
   * <p>Requests stay on the worker, and the render thread only reads the latest roster.
   */
  public static void tick() { current.update(); }

  private void update() {
    Minecraft mc = Minecraft.getMinecraft();
    long now = System.currentTimeMillis();
    try {
      if (token == null) {
        if (now >= nextSession && !signingIn && mc.getSession() != null) {
          String access = mc.getSession().getToken();
          if (access == null || access.length() < 20 || mc.getSession().getProfile().getId() == null) {
            needsMicrosoft = true;
            nextSession = now + 30_000L;
            return;
          }
          signingIn = true;
          Session session = mc.getSession();
          worker.execute(() -> signIn(session));
        }
        return;
      }
      if (now >= nextHeartbeat && !busyHeartbeat) {
        busyHeartbeat = true;
        worker.execute(new Runnable() {
          @Override public void run() { heartbeat(); }
        });
      }
      // never look up the players in a replay
      if (!ReplayState.active) roster.tick(mc, worker);
    } catch (Throwable error) {
      Sui.reportOnce("sapphire online tick", error);
    }
  }

  private void signIn(Session session) {
    try {
      String uuid = session.getProfile().getId().toString();
      String name = session.getUsername();
      // Verified sign-in: the service hands out a server id and the game joins it at Mojang's session server, as it does
      // for an online-mode server; the service then asks Mojang (hasJoined) whether this account joined it. The access

      JsonObject start = new JsonObject();
      start.addProperty("uuid", uuid);
      start.addProperty("name", name);
      JsonObject s = call("POST", "/v1/session/start", start);
      String serverId = s.has("serverId") ? s.get("serverId").getAsString() : null;
      if (serverId != null && this == current) joinMojang(session, serverId);
      JsonObject body = new JsonObject();
      body.addProperty("uuid", uuid);
      body.addProperty("name", name);
      body.addProperty("version", Sui.VERSION);
      if (serverId != null) body.addProperty("serverId", serverId);
      JsonObject reply = call("POST", "/v1/session", body);
      if (reply.has("heartbeatSeconds")) heartbeatMs = Math.max(15, Math.min(300, reply.get("heartbeatSeconds").getAsInt())) * 1000L;
      JsonObject user = reply.getAsJsonObject("user");
      self = new Info(str(user, "uuid"), str(user, "name"), str(user, "rank"), str(user, "cape"), flag(user, "legacy"));
      try {
        selfUuid = UUID.fromString(self.uuid);
      } catch (IllegalArgumentException e) {
        selfUuid = null;
      }
      token = reply.get("token").getAsString();
      status = "Connected";
      needsMicrosoft = false;
      backoff = 10_000L;
      nextHeartbeat = 0;
      try {
        Ranks.update(call("GET", "/v1/ranks", null).getAsJsonArray("ranks"));
      } catch (Exception ignored) {
        // the built-in table is used instead
      }
    } catch (Exception e) {
      if (loginRefused && e instanceof ApiException && (((ApiException) e).code == 401 || ((ApiException) e).code == 400)) {
        // this is an offline account. the service only accepts accounts Mojang confirms, so asking again soon cannot
        // help
        needsMicrosoft = true;
        status = "Needs a Microsoft account";
        nextSession = System.currentTimeMillis() + 30 * 60_000L;
      } else {
        status = "Offline";
        nextSession = System.currentTimeMillis() + backoff;
        backoff = Math.min(backoff * 2, 300_000L);
      }
    } finally {
      signingIn = false;
    }
  }

  /**
   * Join the server ID of the sign-in on Mojang's session server with the game's own login, as the game does for an
   * online-mode server.
   *
   * <p>Sets {@code loginRefused} if there is no usable Minecraft login. Offline launchers pass no real token, and Mojang
   * refuses one it does not accept.
   */
  private void joinMojang(Session session, String serverId) {
    Minecraft mc = Minecraft.getMinecraft();
    String access = session.getToken();
    loginRefused = false;
    if (access == null || access.length() < 20) {
      loginRefused = true;
      return;
    }
    try {
      mc.getSessionService().joinServer(session.getProfile(), access, serverId);
    } catch (com.mojang.authlib.exceptions.AuthenticationUnavailableException mojangDown) {
      // Mojang cannot be reached, so the service refuses this sign-in and it is tried again later
    } catch (com.mojang.authlib.exceptions.AuthenticationException refused) {
      loginRefused = true;
    } catch (Exception notJoined) {
      // anything else is tried again later
    }
  }

  private void heartbeat() {
    try {
      JsonObject body = new JsonObject();
      // the builds that are in use, which is empty without the launcher
      String sapphire = dev.sui.report.LogSender.sapphireVersion();
      if (!sapphire.isEmpty()) body.addProperty("sapphire", sapphire);
      body.addProperty("minecraft", dev.sui.report.LogSender.MINECRAFT);
      body.addProperty("renderer", "vulkan");
      if (CLIENT_ID != null && !CLIENT_ID.isEmpty()) body.addProperty("client", CLIENT_ID);
      long sent = System.currentTimeMillis();
      body.addProperty("level", Extras.LEVEL);
      String extra = str(call("POST", "/v1/presence", body), "extra");
      selfUntil = sent + 45_000L;
      nextHeartbeat = System.currentTimeMillis() + heartbeatMs;
      status = "Connected";
      extra(extra, body);
    } catch (Exception e) {
      nextHeartbeat = System.currentTimeMillis() + 15_000L;
    } finally {
      busyHeartbeat = false;
    }
  }

  /**
   * Fetch the extra the service has for this player if it changed.
   */
  private void extra(String id, JsonObject body) {
    if (!Extras.served() || id.equals(Extras.id())) return;
    try {
      Extras.give(id, id.isEmpty() ? null : Base64.getDecoder().decode(str(call("POST", "/v1/extra", body), "jar")));
    } catch (Exception | LinkageError error) {
      Sui.reportOnce("extra", error);
    }
  }

  /**
   * An error the service answered with. Its message is meant to be shown.
   */
  static final class ApiException extends IOException {
    final int code;

    ApiException(int code, String message) {
      super(message);
      this.code = code;
    }
  }

  private static String api0() {
    String base = apiBase;
    if (base == null) {
      // another API server is only for development and test builds, as a release always talks to Sapphire's own
      boolean test = dev.sui.Release.DEV;
      String key = test ? System.getProperty("sapphire.apiKey") : null;
      base = test ? System.getProperty("sapphire.api") : null;
      if (test && (base == null || base.isEmpty())) {
        base = System.getenv("SAPPHIRE_API");
        key = System.getenv("SAPPHIRE_API_KEY");
      }
      if (test && (base == null || base.isEmpty())) {
        JsonObject file = fromFile();
        base = text(file, "api");
        key = text(file, "apiKey");
      }
      if (base == null || base.isEmpty()) {
        base = DEFAULT_API;
        key = null;
      }
      while (base.endsWith("/")) base = base.substring(0, base.length() - 1);
      // another service, such as a local test server, brings its own key. Sapphire's own is pinned in Sealed
      serviceKey = Sealed.key(key != null && !key.isEmpty() ? key : Sealed.PINNED);
      apiBase = base;
    }
    return base;
  }

  private static volatile byte[] serviceKey;

  private static JsonObject fromFile() {
    try {
      File f = new File(Minecraft.getMinecraft().mcDataDir, "config/sapphire-network.json");
      if (!f.isFile()) return null;
      try (InputStreamReader in = new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8)) {
        return new JsonParser().parse(in).getAsJsonObject();
      }
    } catch (Exception e) {
      return null;
    }
  }

  private static String text(JsonObject o, String key) {
    return o != null && o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString().trim() : null;
  }

  /**
   * Send one sealed call to the service, see {@link Sealed}.
   *
   * <p>The method, path, token and body travel inside it. Only throws if the service could not be reached or the reply is
   * not its own.
   * @return The status and the reply object of the service.
   */
  static Object[] sealedCall(String method, String path, JsonObject body, String token) throws IOException {
    String base = api0();
    byte[] key = serviceKey;
    if (key == null) throw new IOException("Sapphire is not set up in this build");
    JsonObject inner = new JsonObject();
    inner.addProperty("m", method);
    inner.addProperty("p", path);
    if (token != null) inner.addProperty("a", token);
    if (body != null) inner.add("b", body);
    Sealed.Call call = Sealed.seal(key, inner.toString().getBytes(StandardCharsets.UTF_8));
    HttpURLConnection c = (HttpURLConnection) new URL(base + "/v1/x").openConnection();
    c.setConnectTimeout(4000);
    c.setReadTimeout(6000);
    c.setRequestMethod("POST");
    c.setRequestProperty("User-Agent", "Sapphire/" + Sui.VERSION);
    c.setRequestProperty("Content-Type", "application/octet-stream");
    c.setDoOutput(true);
    c.setFixedLengthStreamingMode(call.request.length);
    try (OutputStream out = c.getOutputStream()) { out.write(call.request); }
    int status = c.getResponseCode();
    InputStream in = status >= 400 ? c.getErrorStream() : c.getInputStream();
    byte[] raw = in == null ? new byte[0] : readAll(in);
    JsonObject reply;
    try {
      if (status != 200) {
        // the call was refused before it was opened, because the service is overloaded or not set up. this is a plain
        // error
        String text = new String(raw, StandardCharsets.UTF_8);
        return new Object[] {status, text.isEmpty() ? new JsonObject() : new JsonParser().parse(text).getAsJsonObject()};
      }
      reply = new JsonParser().parse(new String(call.open(raw), StandardCharsets.UTF_8)).getAsJsonObject();
      JsonElement b = reply.get("b");
      return new Object[] {reply.get("s").getAsInt(), b != null && b.isJsonObject() ? b.getAsJsonObject() : new JsonObject()};
    } catch (RuntimeException e) {
      throw new IOException("bad reply from Sapphire");
    }
  }

  /**
   * Send a sealed call that needs no sign-in, such as for the server table or the rough location.
   */
  public static JsonObject publicCall(String method, String path) throws IOException {
    Object[] result = sealedCall(method, path, null, null);
    int code = (Integer) result[0];
    JsonObject o = (JsonObject) result[1];
    if (code >= 400) {
      String error = SafeText.safeText(str(o, "error"), 80);
      throw new ApiException(code, error.isEmpty() ? "Error " + code : error);
    }
    return o;
  }

  /**
   * Send a sealed GET or POST with JSON.
   *
   * @return The reply object.
   */
  JsonObject call(String method, String path, JsonObject body) throws IOException {
    if (this != current) throw new IOException("Account changed");
    String t = token;
    Object[] result = sealedCall(method, path, body, path.equals("/v1/session") ? null : t);
    int code = (Integer) result[0];
    JsonObject o = (JsonObject) result[1];
    if (code == 401 && !path.equals("/v1/session")) {
      // sign in again
      token = null;
      selfUntil = 0;
      roster.clear();
      status = "Signing in";
      nextSession = 0;
    }
    if (code >= 400) {
      String error = SafeText.safeText(str(o, "error"), 80);
      throw new ApiException(code, error.isEmpty() ? "Error " + code : error);
    }
    return o;
  }

  /**
   * Download raw bytes, such as those of a cape.
   */
  public static byte[] fetch(String path) throws IOException {
    HttpURLConnection c = (HttpURLConnection) new URL(api0() + path).openConnection();
    c.setConnectTimeout(4000);
    c.setReadTimeout(8000);
    c.setRequestProperty("User-Agent", "Sapphire/" + Sui.VERSION);
    if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode());
    try (InputStream in = c.getInputStream()) { return readAll(in); }
  }

  private static byte[] readAll(InputStream in) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    byte[] buffer = new byte[8192];
    int n;
    long total = 0;
    while ((n = in.read(buffer)) > 0) {
      total += n;
      if (total > 4_000_000L) throw new IOException("reply too large");
      out.write(buffer, 0, n);
    }
    return out.toByteArray();
  }

  /**
   * Returns a text or number field.
   *
   * <p>This is an empty string if it is missing, an object or an array, so a bad reply never throws here.
   */
  private static String str(JsonObject o, String key) {
    JsonElement e = o.get(key);
    return e == null || !e.isJsonPrimitive() ? "" : e.getAsString();
  }

  /**
   * Returns a yes/no field, such as "legacy". It counts as no if it is missing.
   */
  static boolean flag(JsonObject o, String key) {
    JsonElement e = o == null ? null : o.get(key);
    return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isBoolean() && e.getAsBoolean();
  }
}
