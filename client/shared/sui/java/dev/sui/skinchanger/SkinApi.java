package dev.sui.skinchanger;

import dev.sapphire.text.T;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;

/**
 * Mojang's skin endpoints. Blocking: call from {@link SkinLibrary}'s worker.
 */
final class SkinApi {
  static final String PROFILE = "https://api.minecraftservices.com/minecraft/profile";
  private static final int CONNECT_MS = 15_000, UPLOAD_MS = 30_000, LIMIT = 1 << 20;

  private SkinApi() {}

  /**
   * A skin as Mojang serves it, with the URL of its texture and its arm model.
   */
  static final class Skin {
    final String url;
    final boolean slim;

    Skin(String url, boolean slim) {
      this.url = url;
      this.slim = slim;
    }
  }

  /**
   * A cape the account owns, with Mojang's ID and name, the URL of its texture and whether it is worn.
   */
  static final class Cape {
    final String id, name, url;
    final boolean active;

    Cape(String id, String name, String url, boolean active) {
      this.id = id;
      this.name = name;
      this.url = url;
      this.active = active;
    }
  }

  static final class Profile {
    final Skin skin;
    final java.util.List<Cape> capes;

    Profile(Skin skin, java.util.List<Cape> capes) {
      this.skin = skin;
      this.capes = capes;
    }
  }

  static final class Failure extends Exception {
    Failure(String message) { super(message); }
  }

  /**
   * Returns the active skin of the signed-in account, or null if it has none, along with the capes it owns.
   */
  static Profile profile(String token) throws IOException, Failure {
    HttpURLConnection connection = open(PROFILE, CONNECT_MS);
    connection.setRequestProperty("Authorization", "Bearer " + token);
    JsonObject profile = read(connection);
    return new Profile(activeSkin(profile), capes(profile));
  }

  /**
   * Wear a cape the account owns.
   *
   * @param id The cape, or null for none.
   */
  static void wearCape(String token, String id) throws IOException, Failure {
    HttpURLConnection connection = open(PROFILE + "/capes/active", CONNECT_MS);
    connection.setRequestProperty("Authorization", "Bearer " + token);
    if (id == null) connection.setRequestMethod("DELETE");
    else {
      JsonObject body = new JsonObject();
      body.addProperty("capeId", id);
      connection.setRequestMethod("PUT");
      connection.setDoOutput(true);
      connection.setRequestProperty("Content-Type", "application/json");
      try (OutputStream out = connection.getOutputStream()) {
        out.write(body.toString().getBytes(StandardCharsets.UTF_8));
      }
    }
    read(connection);
  }

  private static java.util.List<Cape> capes(JsonObject profile) {
    java.util.List<Cape> out = new java.util.ArrayList<Cape>();
    JsonElement capes = profile.get("capes");
    if (capes == null || !capes.isJsonArray()) return out;
    for (JsonElement element : capes.getAsJsonArray()) {
      if (!element.isJsonObject()) continue;
      JsonObject cape = element.getAsJsonObject();
      String id = string(cape, "id"), url = string(cape, "url"), name = string(cape, "alias");
      if (id == null || url == null) continue;
      out.add(new Cape(id, name == null || name.isEmpty() ? "Cape" : name, url.replaceFirst("^http:", "https:"),
          "ACTIVE".equalsIgnoreCase(string(cape, "state"))));
    }
    return out;
  }

  /**
   * Upload a skin to the account.
   *
   * @return The new active skin of the account.
   */
  static Skin upload(String token, boolean slim, byte[] image) throws IOException, Failure {
    String boundary = "----Sapphire" + UUID.randomUUID().toString().replace("-", "");
    ByteArrayOutputStream body = new ByteArrayOutputStream(image.length + 512);
    String head = "--" + boundary + "\r\nContent-Disposition: form-data; name=\"variant\"\r\n\r\n" + (slim ? "slim" : "classic")
        + "\r\n--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"skin.png\"\r\nContent-Type: image/png\r\n\r\n";
    body.write(head.getBytes(StandardCharsets.UTF_8));
    body.write(image);
    body.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
    HttpURLConnection connection = open(PROFILE + "/skins", UPLOAD_MS);
    connection.setRequestMethod("POST");
    connection.setDoOutput(true);
    connection.setRequestProperty("Authorization", "Bearer " + token);
    connection.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary + "; charset=utf-8");
    connection.setFixedLengthStreamingMode(body.size());
    try (OutputStream out = connection.getOutputStream()) {
      body.writeTo(out);
    }
    Skin skin = activeSkin(read(connection));
    if (skin == null) throw new Failure("Mojang did not return the new skin");
    return skin;
  }

  /**
   * Returns the current skin of another player by name.
   */
  static Skin player(String name) throws IOException, Failure {
    HttpURLConnection lookup = open("https://api.mojang.com/users/profiles/minecraft/" + URLEncoder.encode(name, "UTF-8"), CONNECT_MS);
    if (lookup.getResponseCode() == 204 || lookup.getResponseCode() == 404) throw new Failure(T.f("No player is called %s", name));
    JsonObject user = read(lookup);
    String id = string(user, "id");
    if (id == null) throw new Failure(T.f("No player is called %s", name));
    JsonObject profile = read(open("https://sessionserver.mojang.com/session/minecraft/profile/" + id, CONNECT_MS));
    JsonElement properties = profile.get("properties");
    if (properties != null && properties.isJsonArray()) {
      for (JsonElement property : properties.getAsJsonArray()) {
        if (!property.isJsonObject() || !"textures".equals(string(property.getAsJsonObject(), "name"))) continue;
        String value = string(property.getAsJsonObject(), "value");
        if (value == null) break;
        JsonObject textures = parse(new String(Base64.getDecoder().decode(value), StandardCharsets.UTF_8));
        JsonObject all = object(textures, "textures"), skin = object(all, "SKIN");
        String url = string(skin, "url");
        if (url == null) break;
        return new Skin(url.replaceFirst("^http:", "https:"), "slim".equals(string(object(skin, "metadata"), "model")));
      }
    }
    throw new Failure(T.f("%s uses the default skin", name));
  }

  /**
   * Download an image.
   *
   * <p>Rejects anything that is not a small image.
   */
  static byte[] download(String url) throws IOException, Failure {
    if (!url.startsWith("https://") && !url.startsWith("http://"))
      throw new Failure("Invalid skin URL. Please provide a direct link to the skin's image.");
    HttpURLConnection connection = open(url, CONNECT_MS);
    int status = connection.getResponseCode();
    if (status < 200 || status >= 300) throw new Failure("Invalid skin URL. Please provide a direct link to the skin's image.");
    byte[] data = bytes(connection.getInputStream());
    if (data.length == 0) throw new Failure("Invalid skin URL. Please provide a direct link to the skin's image.");
    return data;
  }

  private static Skin activeSkin(JsonObject profile) {
    JsonElement skins = profile.get("skins");
    if (skins == null || !skins.isJsonArray()) return null;
    JsonArray list = skins.getAsJsonArray();
    for (JsonElement element : list) {
      if (!element.isJsonObject()) continue;
      JsonObject skin = element.getAsJsonObject();
      if (!"ACTIVE".equalsIgnoreCase(string(skin, "state"))) continue;
      String url = string(skin, "url");
      if (url != null) return new Skin(url.replaceFirst("^http:", "https:"), "SLIM".equalsIgnoreCase(string(skin, "variant")));
    }
    return null;
  }

  private static HttpURLConnection open(String url, int timeout) throws IOException {
    HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
    connection.setConnectTimeout(CONNECT_MS);
    connection.setReadTimeout(timeout);
    connection.setInstanceFollowRedirects(true);
    connection.setRequestProperty("User-Agent", "Sapphire");
    connection.setRequestProperty("Accept", "application/json");
    return connection;
  }

  /**
   * The JSON answer of a request, or a player-facing error for a failed one.
   */
  private static JsonObject read(HttpURLConnection connection) throws IOException, Failure {
    int status = connection.getResponseCode();
    if (status == 401) throw new Failure("Your sign-in has expired. Sign in again in the Sapphire launcher.");
    if (status == 429) throw new Failure("Rate limited by Mojang. Please try again later.");
    InputStream stream = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
    String body = stream == null ? "" : new String(bytes(stream), StandardCharsets.UTF_8);
    if (status >= 200 && status < 300) return parse(body);
    try {
      String error = string(parse(body), "errorMessage");
      if ("Could not read image data.".equals(error) || "Invalid skin image".equals(error))
        throw new Failure("Invalid skin URL. Please provide a direct link to the skin's image.");
      if (error != null && !error.isEmpty()) throw new Failure(error);
    } catch (RuntimeException ignored) {
    }
    throw new Failure(T.f("Non-200 status code %s received from server", status));
  }

  private static byte[] bytes(InputStream stream) throws IOException, Failure {
    try (InputStream in = stream) {
      ByteArrayOutputStream out = new ByteArrayOutputStream();
      byte[] buffer = new byte[8192];
      for (int n; (n = in.read(buffer)) > 0; ) {
        out.write(buffer, 0, n);
        if (out.size() > LIMIT) throw new Failure("That file is too large to be a skin");
      }
      return out.toByteArray();
    }
  }

  private static JsonObject parse(String text) {
    if (text == null || text.trim().isEmpty()) return new JsonObject();
    JsonElement element = new JsonParser().parse(text);
    return element.isJsonObject() ? element.getAsJsonObject() : new JsonObject();
  }

  private static JsonObject object(JsonObject parent, String key) {
    JsonElement value = parent == null ? null : parent.get(key);
    return value != null && value.isJsonObject() ? value.getAsJsonObject() : null;
  }

  private static String string(JsonObject parent, String key) {
    JsonElement value = parent == null ? null : parent.get(key);
    return value != null && value.isJsonPrimitive() ? value.getAsString() : null;
  }
}
