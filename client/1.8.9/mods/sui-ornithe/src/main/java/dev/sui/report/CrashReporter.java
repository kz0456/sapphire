package dev.sui.report;

import dev.sui.Sui;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Sends internal errors (see {@link Sui#reportOnce}) and game crashes to Sapphire's own service, tagged with the id of
 * the install and never with a Minecraft account.
 *
 * <p>Only games started by Sapphire's launcher report. Known noise is filtered out, and an error is sent once per session.
 *
 * <p>No public method ever throws into its caller or blocks the render and tick threads.
 */
public final class CrashReporter {
  private static final String PATH = "/v1/report/crash";
  private static final Set<String> REPORTED = ConcurrentHashMap.newKeySet();

  /**
   * The texts of errors that are not reported: the player's own network, or an optional mod that is not installed.
   *
   * <p>Checked against the area, the exception and its cause.
   */
  private static final String[] SKIP_IF_CONTAINS = {
      "UnknownHostException", "SocketTimeoutException", "ConnectException", "NoRouteToHostException",
      "SSLHandshakeException", "ClassNotFoundException", "NoClassDefFoundError",
  };

  private CrashReporter() {}

  public static void report(String area, Throwable error) {
    try {
      if (error == null || shouldSkip(area, error)) return;
      String installId = installId();
      // not launched through Sapphire's own launcher
      if (installId == null || installId.isEmpty()) return;
      String key = area + '|' + error.getClass().getName();
      // one report per area and error type in a session
      if (!REPORTED.add(key)) return;
      String message = String.valueOf(error.getMessage());
      String stack = stackTraceOf(error);
      sendAsync(installId, area, message, stack);
    } catch (Throwable ignored) {
      // reporting a crash must never cause one
    }
  }

  private static boolean shouldSkip(String area, Throwable error) {
    if (matches(area) || matches(error.toString())) return true;
    Throwable cause = error.getCause();
    return cause != null && cause != error && matches(cause.toString());
  }

  private static boolean matches(String text) {
    if (text == null) return false;
    for (String bad : SKIP_IF_CONTAINS) if (text.contains(bad)) return true;
    return false;
  }

  private static String stackTraceOf(Throwable error) {
    StringWriter buffer = new StringWriter();
    error.printStackTrace(new PrintWriter(buffer));
    String text = buffer.toString();
    return text.length() > 4000 ? text.substring(0, 4000) : text;
  }

  private static void sendAsync(String installId, String area, String message, String stack) {
    Thread thread = new Thread(() -> {
      try { send(installId, area, message, stack); } catch (Throwable ignored) { }
    }, "sapphire-crash-report");
    thread.setDaemon(true);
    thread.start();
  }

  private static void send(String installId, String area, String message, String stack) throws IOException {
    StringBuilder body = new StringBuilder();
    body.append("{\"installId\":\"").append(installId).append('"')
        .append(",\"area\":\"").append(escape(area)).append('"')
        .append(",\"message\":\"").append(escape(message)).append('"')
        .append(",\"stack\":\"").append(escape(stack)).append('"')
        .append(",\"version\":\"").append(escape(Sui.VERSION)).append('"')
        .append('}');
    byte[] data = body.toString().getBytes(StandardCharsets.UTF_8);
    HttpURLConnection connection = (HttpURLConnection) new URL(apiBase() + PATH).openConnection();
    connection.setConnectTimeout(6000);
    connection.setReadTimeout(6000);
    connection.setRequestMethod("POST");
    connection.setDoOutput(true);
    connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
    connection.setRequestProperty("User-Agent", "Sapphire/" + Sui.VERSION);
    try (OutputStream out = connection.getOutputStream()) { out.write(data); }
    connection.getResponseCode();
    connection.disconnect();
  }

  private static String apiBase() {
    return dev.sui.social.SapphireNet.api();
  }

  private static volatile String installId;

  /**
   * Returns the launcher's id of this install (-Dsapphire.installId), or the one in the game folder that Send logs uses
   * as well.
   *
   * @return The id, or null when the game was not started by Sapphire's launcher.
   */
  private static String installId() {
    String id = installId;
    if (id != null) return id;
    id = System.getProperty("sapphire.installId", "").trim();
    if (id.isEmpty() && !System.getProperty("sapphire.launchInstance", "").isEmpty()) {
      id = dev.sui.report.LogSender.installId(net.minecraft.client.Minecraft.getMinecraft().mcDataDir);
    }
    if (!id.matches("[0-9a-fA-F-]{36}")) id = "";
    installId = id;
    return id;
  }

  private static String escape(String text) {
    if (text == null) return "";
    StringBuilder out = new StringBuilder(text.length());
    for (int i = 0; i < text.length(); i++) {
      char c = text.charAt(i);
      switch (c) {
        case '\\': out.append("\\\\"); break;
        case '"': out.append("\\\""); break;
        case '\n': out.append("\\n"); break;
        case '\r': out.append("\\r"); break;
        case '\t': out.append("\\t"); break;
        default:
          if (c < 0x20) out.append(String.format("\\u%04x", (int) c));
          else out.append(c);
      }
    }
    return out.toString();
  }
}
