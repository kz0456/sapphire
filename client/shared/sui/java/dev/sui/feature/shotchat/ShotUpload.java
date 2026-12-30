package dev.sui.feature.shotchat;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;







final class ShotUpload {
  /**
   * The maximum size of a picture allowed by the service, which is 8 MB.
   */
  static final long MAX_BYTES = 8L * 1024 * 1024;

  private ShotUpload() {}

  /**
   * Uploads the file and returns its https link.
   */
  static String upload(File file) throws IOException {
    if (file.length() > MAX_BYTES) throw new IOException("the picture is larger than 8 MB");
    byte[] picture = Files.readAllBytes(file.toPath());
    String name = file.getName().toLowerCase(java.util.Locale.ROOT);
    String type = name.endsWith(".jpg") || name.endsWith(".jpeg") ? "image/jpeg" : "image/png";
    HttpURLConnection http = (HttpURLConnection) new URL(dev.sui.social.SapphireNet.api() + "/v1/screenshots").openConnection();
    try {
      http.setConnectTimeout(10_000);
      http.setReadTimeout(60_000);
      http.setDoOutput(true);
      http.setRequestMethod("POST");
      http.setRequestProperty("Content-Type", type);
      http.setRequestProperty("Accept", "application/json");
      http.setRequestProperty("User-Agent", "Sapphire/" + dev.sui.Sui.VERSION);
      String token = dev.sui.social.SapphireNet.token();
      if (token != null) http.setRequestProperty("Authorization", "Bearer " + token);
      http.setFixedLengthStreamingMode(picture.length);
      try (OutputStream out = http.getOutputStream()) {
        out.write(picture);
      }
      int code = http.getResponseCode();
      InputStream in = code >= 400 ? http.getErrorStream() : http.getInputStream();
      String answer = "";
      if (in != null) {
        try (InputStream stream = in) {
          ByteArrayOutputStream got = new ByteArrayOutputStream();
          byte[] buf = new byte[1024];
          for (int n; (n = stream.read(buf)) > 0 && got.size() < 8192; ) got.write(buf, 0, n);
          answer = new String(got.toByteArray(), StandardCharsets.UTF_8);
        }
      }
      String link = field(answer, "url");
      if (code != 200 || link == null || !link.startsWith("https://") || link.indexOf(' ') >= 0) {
        String error = field(answer, "error");
        throw new IOException(error != null ? error : "Sapphire answered HTTP " + code);
      }
      return link;
    } finally {
      http.disconnect();
    }
  }

  private static String field(String json, String name) {
    try {
      JsonElement root = new JsonParser().parse(json);
      if (!root.isJsonObject()) return null;
      JsonObject o = root.getAsJsonObject();
      return o.has(name) && o.get(name).isJsonPrimitive() ? o.get(name).getAsString() : null;
    } catch (RuntimeException notJson) {
      return null;
    }
  }
}
