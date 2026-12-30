package dev.sui.feature.skyclock;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.sui.Sui;
import java.io.IOException;








final class RoughLocation {
  private static final String PATH = "/v1/location";
  private static final long RETRY_MS = 30_000L;

  private volatile double[] latLon;
  private volatile boolean busy;
  private volatile long nextTryAt;
  private volatile long fetchedForDay = Long.MIN_VALUE;

  /**
   * Returns the latitude and longitude in degrees, or null while unknown.
   */
  double[] latLon() {
    return latLon;
  }

  /**
   * Start a lookup if none is known for this local day and the retry pause is over.
   *
   * <p>This never blocks.
   */
  void refresh(long localDay) {
    if (busy || fetchedForDay == localDay) return;
    long now = System.currentTimeMillis();
    if (now < nextTryAt) return;
    busy = true;
    Thread worker = new Thread(() -> lookUp(localDay), "sapphire sky location");
    worker.setDaemon(true);
    worker.start();
  }

  private void lookUp(long localDay) {
    try {
      Exception last = null;
      try {
        double[] found = parse(dev.sui.social.SapphireNet.publicCall("GET", PATH).toString());
        if (found != null) {
          latLon = found;
          fetchedForDay = localDay;
          return;
        }
      } catch (Exception e) {
        last = e;
      }
      nextTryAt = System.currentTimeMillis() + RETRY_MS;
      Sui.reportOnce("Time Changer location lookup", last != null ? last : new IOException("no position in the answer"));
    } catch (Throwable error) {
      nextTryAt = System.currentTimeMillis() + RETRY_MS;
      Sui.reportOnce("Time Changer location lookup", error);
    } finally {
      busy = false;
    }
  }

  /**
   * Reads the latitude and longitude from the answer. Returns null when either is missing or out of range.
   */
  static double[] parse(String json) {
    JsonElement root = new JsonParser().parse(json);
    if (!root.isJsonObject()) return null;
    JsonObject o = root.getAsJsonObject();
    if (!o.has("latitude") || !o.has("longitude")) return null;
    double lat = o.get("latitude").getAsDouble();
    double lon = o.get("longitude").getAsDouble();
    if (Double.isNaN(lat) || Double.isNaN(lon) || Math.abs(lat) > 90 || Math.abs(lon) > 180) return null;
    return new double[] {lat, lon};
  }
}
