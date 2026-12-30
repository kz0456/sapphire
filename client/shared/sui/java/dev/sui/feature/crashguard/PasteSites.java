package dev.sui.feature.crashguard;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;






final class PasteSites {
  private static final int CONNECT_MS = 10_000;
  private static final int READ_MS = 30_000;

  private PasteSites() {}

  /**
   * Upload a text.
   *
   * @return The link to share.
   */
  static String upload(String site, String text) throws IOException {
    String answer = post(dev.sui.social.SapphireNet.api() + "/v1/paste", "text/plain; charset=utf-8", text.getBytes(StandardCharsets.UTF_8));
    String link = field(answer, "url");
    if (link == null || !link.startsWith("https://")) {
      String error = field(answer, "error");
      throw new IOException(error != null ? error : "Sapphire gave no link");
    }
    return link;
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

  private static String post(String address, String type, byte[] body) throws IOException {
    HttpURLConnection http = (HttpURLConnection) new URL(address).openConnection();
    try {
      http.setConnectTimeout(CONNECT_MS);
      http.setReadTimeout(READ_MS);
      http.setDoOutput(true);
      http.setRequestMethod("POST");
      http.setRequestProperty("Content-Type", type);
      http.setRequestProperty("User-Agent", "Sapphire/" + dev.sui.Sui.VERSION);
      http.setFixedLengthStreamingMode(body.length);
      try (OutputStream out = http.getOutputStream()) {
        out.write(body);
      }
      int code = http.getResponseCode();
      InputStream in = code >= 400 ? http.getErrorStream() : http.getInputStream();
      String answer = in == null ? "" : read(in);
      if (code >= 400 && field(answer, "error") == null) throw new IOException("HTTP " + code);
      return answer;
    } finally {
      http.disconnect();
    }
  }

  private static String read(InputStream in) throws IOException {
    try (InputStream stream = in) {
      ByteArrayOutputStream out = new ByteArrayOutputStream();
      byte[] buf = new byte[4096];
      for (int n; (n = stream.read(buf)) > 0 && out.size() < 1 << 20; ) out.write(buf, 0, n);
      return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }
  }
}
