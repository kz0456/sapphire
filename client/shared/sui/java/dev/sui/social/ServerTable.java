package dev.sui.social;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.sui.Sui;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import net.minecraft.client.Minecraft;

/**
 * Knows which servers get which treatment, as told by Sapphire's service.
 *
 * <p>The game contains no server names. The service sends salted hashes, and the game hashes the address it connects to
 * and each parent domain in the same way. Tags are single letters defined by the service, see {@code client_config} in
 * sapphire_api.py. The table is stored on disk between runs, so a known server keeps working offline. Without a table,
 * every lookup says no, and the features that depend on it stay off until the service has answered once.
 */
public final class ServerTable {
  private static final String CACHE = "config/sapphire-cache.bin";
  private static final long RETRY_MS = 60_000L;

  private static final class Table {
    final byte[] salt;
    final Map<String, String> tags;
    final JsonObject values;
    final long expires;

    Table(byte[] salt, Map<String, String> tags, JsonObject values, long expires) {
      this.salt = salt;
      this.tags = tags;
      this.values = values;
      this.expires = expires;
    }
  }

  private static volatile Table table;
  private static volatile boolean loaded, busy;
  private static volatile long nextTry;

  private ServerTable() {}

  /**
   * Whether the service gives this server address or one of its parent domains a tag.
   *
   * @param address The host with an optional port.
   */
  public static boolean tagged(String address, String tag) {
    Table t = current();
    String host = host(address);
    if (t == null || host == null) return false;
    for (String domain = host; domain.indexOf('.') > 0; domain = domain.substring(domain.indexOf('.') + 1)) {
      String tags = t.tags.get(hash(t.salt, domain));
      if (tags != null && tags.contains(tag)) return true;
    }
    return false;
  }

  /**
   * Returns a value the service sends with the table, or null if there is none.
   */
  public static String value(String key) {
    Table t = current();
    if (t == null) return null;
    JsonElement e = t.values;
    for (String part : key.split("\\.")) {
      if (e == null || !e.isJsonObject()) return null;
      e = e.getAsJsonObject().get(part);
    }
    return e != null && e.isJsonPrimitive() ? e.getAsString() : null;
  }

  /**
   * Load the saved table once, and ask the service again when it is due.
   *
   * <p>Called every tick and never blocks.
   */
  public static void tick() {
    current();
  }

  /**
   * Use a reply as the table and never ask the service.
   *
   * <p>Used by checks that run without the game.
   */
  static void use(JsonObject reply) {
    table = parse(reply, System.currentTimeMillis());
    loaded = true;
    nextTry = Long.MAX_VALUE;
  }

  private static Table current() {
    if (!loaded && file() != null) {
      loaded = true;
      table = read();
    }
    Table t = table;
    long now = System.currentTimeMillis();
    if ((t == null || now >= t.expires) && !busy && now >= nextTry) {
      busy = true;
      Thread worker = new Thread(ServerTable::fetch, "sapphire server table");
      worker.setDaemon(true);
      worker.start();
    }
    return t;
  }

  private static void fetch() {
    try {
      JsonObject reply = SapphireNet.publicCall("GET", "/v1/config");
      Table t = parse(reply, System.currentTimeMillis());
      if (t != null) {
        table = t;
        write(reply);
      }
    } catch (Throwable error) {
      Sui.reportOnce("server table", error);
    } finally {
      nextTry = System.currentTimeMillis() + RETRY_MS;
      busy = false;
    }
  }

  static Table parse(JsonObject o, long fetched) {
    try {
      String salt = o.get("salt").getAsString();
      Map<String, String> tags = new HashMap<>();
      JsonArray servers = o.getAsJsonArray("servers");
      for (JsonElement e : servers) {
        JsonObject entry = e.getAsJsonObject();
        StringBuilder letters = new StringBuilder();
        for (JsonElement tag : entry.getAsJsonArray("t")) letters.append(tag.getAsString());
        tags.put(entry.get("h").getAsString(), letters.toString());
      }
      JsonObject values = new JsonObject();
      for (Map.Entry<String, JsonElement> e : o.entrySet())
        if (e.getValue().isJsonObject()) values.add(e.getKey(), e.getValue());
      long ttl = o.has("ttl") ? Math.max(600, Math.min(86_400, o.get("ttl").getAsLong())) : 21_600;
      byte[] saltBytes = unhex(salt);
      if (saltBytes == null || saltBytes.length != 16) return null;
      return new Table(saltBytes, Collections.unmodifiableMap(tags), values, fetched + ttl * 1000L);
    } catch (RuntimeException e) {
      return null;
    }
  }

  static byte[] unhex(String hex) {
    if (hex == null || hex.length() % 2 != 0) return null;
    byte[] out = new byte[hex.length() / 2];
    for (int i = 0; i < out.length; i++) {
      int hi = Character.digit(hex.charAt(2 * i), 16), lo = Character.digit(hex.charAt(2 * i + 1), 16);
      if (hi < 0 || lo < 0) return null;
      out[i] = (byte) (hi << 4 | lo);
    }
    return out;
  }

  /**
   * Returns the host of an address in lower case without the port or trailing dots, or null if there is none.
   */
  static String host(String address) {
    if (address == null) return null;
    String host = address.trim().toLowerCase(Locale.ROOT);
    int port = host.lastIndexOf(':');
    if (port > 0 && host.indexOf(':') == port) host = host.substring(0, port);
    while (host.endsWith(".")) host = host.substring(0, host.length() - 1);
    return host.isEmpty() || host.length() > 253 ? null : host;
  }

  static String hash(byte[] salt, String domain) {
    try {
      Mac mac = Mac.getInstance("HmacSHA256");
      mac.init(new SecretKeySpec(salt, "HmacSHA256"));
      byte[] h = mac.doFinal(domain.getBytes(StandardCharsets.UTF_8));
      StringBuilder out = new StringBuilder(32);
      for (int i = 0; i < 16; i++) out.append(Character.forDigit((h[i] >> 4) & 15, 16)).append(Character.forDigit(h[i] & 15, 16));
      return out.toString();
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException(e);
    }
  }

  private static byte[][] diskKeys() {
    try {
      byte[] seed = MessageDigest.getInstance("SHA-256").digest(("sapphire cache|" + Sealed.PINNED).getBytes(StandardCharsets.UTF_8));
      return Sealed.keys(seed, seed, seed);
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException(e);
    }
  }

  private static File file() {
    Minecraft mc = Minecraft.getMinecraft();
    return mc == null ? null : new File(mc.mcDataDir, CACHE);
  }

  private static Table read() {
    try {
      File f = file();
      if (f == null || !f.isFile() || f.length() > 1_000_000) return null;
      byte[][] keys = diskKeys();
      byte[] raw = Files.readAllBytes(f.toPath());
      byte[] plain = Sealed.unseal(keys[0], keys[1], raw, 8);
      long fetched = 0;
      for (int i = 0; i < 8; i++) fetched = fetched << 8 | (raw[i] & 255);
      Table t = parse(new JsonParser().parse(new String(plain, StandardCharsets.UTF_8)).getAsJsonObject(), fetched);
      // a saved table can still be used offline, and is updated as soon as the service answers
      return t == null ? null : new Table(t.salt, t.tags, t.values, Math.min(t.expires, System.currentTimeMillis()));
    } catch (Exception e) {
      return null;
    }
  }

  private static void write(JsonObject reply) {
    try {
      File f = file();
      if (f == null) return;
      f.getParentFile().mkdirs();
      long now = System.currentTimeMillis();
      byte[] stamp = new byte[8];
      for (int i = 7; i >= 0; i--) stamp[7 - i] = (byte) (now >>> (8 * i));
      byte[][] keys = diskKeys();
      byte[] sealed = Sealed.seal(keys[0], keys[1], reply.toString().getBytes(StandardCharsets.UTF_8), stamp);
      File part = new File(f.getPath() + ".part");
      Files.write(part.toPath(), sealed);
      Files.move(part.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    } catch (Exception e) {
      Sui.reportOnce("server table save", e);
    }
  }
}
